package com.dev.multithreading.bankTaxDocs.impl;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.StringReader;
import java.io.Writer;
import java.nio.file.Path;

import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;

import com.dev.multithreading.bankTaxDocs.core.exception.TechException;

public class TXFGenerator {
	private static final Logger LOGGER = LoggerFactory.getLogger(TXFGenerator.class);

	@Autowired
	private ResourceLoader resourceLoader;

	@Value("${TAX_DOCS.XSLT.DIR}")
	private Resource inputXSLFilePath;

	public TaxResult generateTXF(TaxParserResponse taxParserResponse, Path outDir, TaxResult taxResult) {
		LOGGER.trace("Generation of PDF started for given PDF batch directory: ", outDir);
		TaxIndex taxIndex = taxResult.getTaxIndex();
		String txfFileName = TaxDocsConstants.DOCUMENT_TYPE + taxParserResponse.getSsn().replace("-", "")
				+ taxIndex.getDocType() + TaxDocsConstants.TXF + taxParserResponse.getTaxYear()
				+ taxIndex.getCorrections() + TaxDocsConstants.TXF_EXTENSION;

		File txfFile = new File(outDir.toString(), txfFileName);

		TransformerFactory factory = TransformerFactory.newInstance();
		try (Writer writer = new BufferedWriter(new FileWriter(txfFile))) {
			Transformer transformer = factory.newTransformer(new StreamSource(getInputXSLFilePath().getInputStream()));
			transformer.transform(new StreamSource(new StringReader(taxParserResponse.getTaxStatement().toString())),
					new StreamResult(writer));
			LOGGER.debug("TXF file{} is generated with size{}", txfFile.getName(), txfFile.length());
		} catch (IOException | TransformerException e) {
			LOGGER.error("Error while generating PDF!");
			throw new TechException(-1000, "Error in txf generation", "Error occurred while generating TXF", e);
		}
		return taxResult;
	}

	private Resource getInputXSLFilePath() {
		return inputXSLFilePath;
	}
}
