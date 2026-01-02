package com.dev.multithreading.bankTaxDocs.impl;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.StringReader;
import java.nio.file.Path;

import javax.xml.XMLConstants;
import javax.xml.transform.Result;
import javax.xml.transform.Source;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.sax.SAXResult;
import javax.xml.transform.stream.StreamSource;

import org.apache.fop.apps.FOPException;
import org.apache.fop.apps.Fop;
import org.apache.fop.apps.FopFactory;
import org.apache.fop.apps.MimeConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;

import com.dev.multithreading.bankTaxDocs.core.exception.TechException;

public class TaxPdfGenerator {
	private static final Logger LOGGER = LoggerFactory.getLogger(TaxPdfGenerator.class);

	@Autowired
	private ResourceLoader resourceLoader;

	@Value("${TAX_DOCS.XSLT.DIR}")
	private String inputXSLFilePath;

	public TaxResult generatePDF(Path outDir, TaxParserResponse taxParserResponse, TaxIndex taxIndex) {
		LOGGER.trace("Generation of PDF started for given PDF batch directory: ", outDir);
		String pdfFileName = TaxDocsConstants.DOCUMENT_TYPE + taxParserResponse.getSsn().replace("-", "")
				+ taxIndex.getDocType() + TaxDocsConstants.PDF + taxParserResponse.getTaxYear()
				+ taxIndex.getCorrections() + TaxDocsConstants.PDF_EXTENSION;

		File pdfFile = new File(outDir.toString(), pdfFileName);
		Resource xsltFile = getInputXSLFilePath(taxParserResponse);
		TaxResult taxResult = new TaxResult();
		try (OutputStream out = new BufferedOutputStream(new FileOutputStream(pdfFile))) {
			FopFactory fopFactory = FopFactory.newInstance(new File(".").toURI());
			Fop fop = fopFactory.newFop(MimeConstants.MIME_PDF, out);
			TransformerFactory factory = TransformerFactory.newInstance();

			// Set secure processing features to prevent XXE attacks
			factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
			factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
			factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");

			Transformer transformer = factory.newTransformer(new StreamSource(xsltFile.getInputStream()));

			String maskedSsn = TaxDocsConstants.SSN_MASK_PATTERN
					+ taxParserResponse.getSsn().substring(taxParserResponse.getSsn().length() - 4);
			String xmlString = taxParserResponse.getTaxStatement().toString().replaceAll(
					TaxDocsConstants.CUST_SSN_OPEN + taxParserResponse.getSsn() + TaxDocsConstants.CUST_SSN_CLOSE,
					TaxDocsConstants.CUST_SSN_OPEN + maskedSsn + TaxDocsConstants.CUST_SSN_CLOSE);
			Source src = new StreamSource(new StringReader(xmlString));
			Result res = new SAXResult(fop.getDefaultHandler());
			transformer.transform(src, res);
			LOGGER.debug("PDF file{} is generated with size{}", pdfFile.getName(), pdfFile.length());
		} catch (FOPException | IOException | TransformerException e) {
			LOGGER.error("Error while generating PDF!");
			throw new TechException(-1000, "Error in pdf generation", "Error occurred while generating PDF", e);
		}
		return taxResult;
	}

	private Resource getInputXSLFilePath(TaxParserResponse taxParserResponse) {
		String xsltFileName = taxParserResponse.getTaxYear() + TaxDocsConstants.PDF + taxParserResponse.getDocType()
				+ TaxDocsConstants.XSL_EXTENSION;
		Resource resource;
		try {
			resource = resourceLoader.getResource(inputXSLFilePath + xsltFileName);
		} catch (Exception e) {
			throw new TechException(-10000, "Error while getting XSLT file data", xsltFileName);
		}
		return resource;
	}
}
