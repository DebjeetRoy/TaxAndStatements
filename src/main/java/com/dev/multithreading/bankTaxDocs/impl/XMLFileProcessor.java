package com.dev.multithreading.bankTaxDocs.impl;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;

import com.dev.multithreading.bankTaxDocs.core.exception.TechException;

public class XMLFileProcessor {
	private static final Logger LOGGER = LoggerFactory.getLogger(XMLFileProcessor.class);

	@Value("${TAX_DOCS.TEMP.PDF.DIR}")
	private String tempDir;

	@Value("${TAX_DOCS.OUTPUT.ZIP_FILE_SIZE}")
	private Long outputZipFileSize;

	@Value("${TAX_DOCS.OUTPUT.PDF_COUNT}")
	private Integer maxNumberOfPdf;

	@Value("${TAX_DOCS.THREAD_POOL_SIZE}")
	private int threadPoolSize;

	@Value("${TAX_DOCS.MAX.RETRY.LIMIT}")
	private Integer maxRetryLimit;

	@Value("${TAX_DOCS.OUTPUT.ZIP_PATH}")
	private String targetDir;

	@Value("${INPUT.FILES.ARCHIVE}")
	private String shouldCleanUp;

	private int pdfCounter;

	private long totalSize = 0l;

	private int pdfBatchCount;

	private int txfBatchCount;

	private String documentType;

	private Map<TaxIndex, TaxDocsConvAuditVO> lastUpdatedIndexes = new HashMap<>();

	private Map<String, String> uniqueDocIdAcctMap = new HashMap<>();

	private String auditUpdateFlag;

	private final TaxPdfGenerator taxPdfGenerator;

	private final ExecutorService executor;

	private final TaxStatementParser taxStatementParser;

	private final TaxPdfZipHandler taxPdfZipHandler;

	private final TaxIndexGenerator taxIndexGenerator;

	private final TaxParserResponseValidator taxParserResponseValidator;

	private final TaxDataFacade taxDataFacade;

	private final TXFGenerator txfGenerator;

	public XMLFileProcessor(TaxPdfGenerator taxPdfGenerator, ExecutorService executor,
			TaxStatementParser taxStatementParser, TaxPdfZipHandler taxPdfZipHandler,
			TaxIndexGenerator taxIndexGenerator, TaxParserResponseValidator taxParserResponseValidator,
			TaxDataFacade taxDataFacade, TXFGenerator txfGenerator) {
		this.taxPdfGenerator = taxPdfGenerator;
		this.executor = executor;
		this.taxStatementParser = taxStatementParser;
		this.taxPdfZipHandler = taxPdfZipHandler;
		this.taxIndexGenerator = taxIndexGenerator;
		this.taxParserResponseValidator = taxParserResponseValidator;
		this.taxDataFacade = taxDataFacade;
		this.txfGenerator = txfGenerator;
	}

	public void processXML(List<TaxFilesDetailsVO> taxFilesDetailsVOList, Map<String, String> parameters) {
		if (taxFilesDetailsVOList.isEmpty()) {
			LOGGER.warn("No tax files records to process {} !!", taxFilesDetailsVOList);
			return;
		}

		long outputZipFileSize = readMaxOutputZipFileSize(parameters);
		int maxNumberOfPdf = readMaxNumberOfPdf(parameters);

		List<CompletableFuture<TaxResult>> taxResultList = new ArrayList<>();
		List<TaxIndex> indexingFieldList = new ArrayList<>();
		List<TaxDocsConvAuditVO> lastModifiedAuditRecords = new ArrayList<>();

		TaxParserResponse taxParserResponse;
		String xmlFileName, xmlContent;

		List<Path> pdfAndTxfBatchDirList = initializeBatchCounters(lastModifiedAuditRecords, parameters,
				indexingFieldList);
		Path pdfBatchDirectory = pdfAndTxfBatchDirList.get(0);
		Path txfBatchDirectory = pdfAndTxfBatchDirList.get(1);

		// Mapping file name to XML contents
		Map<CompletableFuture<TaxResult>, String> lastXmlFileBatch = new ConcurrentHashMap<>();
		Map<String, TaxFilesDetailsVO> fileNameTaxDetailsMap = new ConcurrentHashMap<>();

		for (TaxFilesDetailsVO taxFilesDetailsVO : taxFilesDetailsVOList) {
			xmlFileName = taxFilesDetailsVO.getFileName();
			xmlContent = taxFilesDetailsVO.getXmlContent();
			fileNameTaxDetailsMap.put(xmlFileName, taxFilesDetailsVO);

			try {
				taxParserResponse = taxStatementParser.parseTaxStatement(xmlContent);
				taxParserResponseValidator.validate(taxParserResponse);

				if (taxDataFacade.shouldProcessFile(xmlFileName)) {
					TaxIndex taxIndex = populateTaxIndex(taxParserResponse);
					if (pdfBatchDirectory == null) {
						pdfBatchCount = pdfBatchCount < 9999 ? ++pdfBatchCount : 1;
						pdfBatchDirectory = createBatchDirectory(pdfBatchCount, taxParserResponse,
								TaxDocsConstants.PDF);
					}
					if (txfBatchDirectory == null) {
						txfBatchCount = txfBatchCount < 9999 ? ++txfBatchCount : 1;
						txfBatchDirectory = createBatchDirectory(txfBatchCount, taxParserResponse,
								TaxDocsConstants.PDF);
					}

					CompletableFuture<TaxResult> taxResultCompletableFuture = convertXML2PDF(executor,
							taxParserResponse, pdfBatchDirectory, taxIndex, txfBatchDirectory);
					lastXmlFileBatch.put(taxResultCompletableFuture, xmlFileName);
					taxResultList.add(taxResultCompletableFuture);
					pdfCounter++;

					if (taxResultList.size() >= threadPoolSize) {
						totalSize = processPdfResult(taxResultList, indexingFieldList, totalSize,
								parameters.get(TaxDocsConstants.BATCH_ID), lastXmlFileBatch, pdfBatchDirectory,
								txfBatchDirectory, uniqueDocIdAcctMap, fileNameTaxDetailsMap);
						taxResultList.clear();
					}
					if (pdfCounter == maxNumberOfPdf || totalSize >= outputZipFileSize) {
						totalSize = processPdfResult(taxResultList, indexingFieldList, totalSize,
								parameters.get(TaxDocsConstants.BATCH_ID), lastXmlFileBatch, pdfBatchDirectory,
								txfBatchDirectory, uniqueDocIdAcctMap, fileNameTaxDetailsMap);
						finalizeBatch(pdfBatchDirectory, txfBatchDirectory, indexingFieldList, lastXmlFileBatch,
								uniqueDocIdAcctMap, parameters.get(TaxDocsConstants.BATCH_ID));
						pdfCounter = 0;
						totalSize = 0l;
						pdfBatchDirectory = null;
						txfBatchDirectory = null;
						indexingFieldList.clear();
						taxResultList.clear();
					}
					taxDataFacade.updateTaxFileDetailsStatus(xmlFileName, TaxDocsConstants.STATUS_CONV_COMPLETED,
							taxFilesDetailsVO.getId());
				}
			} catch (Exception e) {
				e.printStackTrace();
			}
		}

		if (null != pdfBatchDirectory && null != txfBatchDirectory) {
			processPdfResAndFinalizeBatch(taxResultList, indexingFieldList, totalSize, pdfBatchDirectory,
					txfBatchDirectory, parameters.get(TaxDocsConstants.BATCH_ID), lastXmlFileBatch,
					fileNameTaxDetailsMap);
			indexingFieldList.clear();
		}
		pdfCounter = 0;
		pdfBatchCount = 0;
		txfBatchCount = 0;

		LOGGER.trace("XML to PDF doc conversion completed successfully !");
	}

	private CompletableFuture<TaxResult> convertXML2PDF(ExecutorService executor, TaxParserResponse taxParserResponse,
			Path pdfBatchDir, TaxIndex taxIndex, Path txfBatchDir) {
		return CompletableFuture
				.supplyAsync(() -> taxPdfGenerator.generatePDF(pdfBatchDir, taxParserResponse, taxIndex), executor)
				.thenComposeAsync(taxResult -> {
					if (TaxDocsConstants.TAX_DOC_TYPE_5498.equals(taxParserResponse.getDocType()))
						return CompletableFuture.completedFuture(taxResult);
					return CompletableFuture.supplyAsync(
							() -> txfGenerator.generateTXF(taxParserResponse, txfBatchDir, taxResult), executor);
				});
	}

	private void processPdfResAndFinalizeBatch(List<CompletableFuture<TaxResult>> taxResultList,
			List<TaxIndex> indexingFieldList, long totalSize, Path pdfBatchDirectory, Path txfBatchDirectory,
			String batchId, Map<CompletableFuture<TaxResult>, String> lastXmlFileBatch,
			Map<String, TaxFilesDetailsVO> fileNameTaxDetailsMap) {

		if (!taxResultList.isEmpty()) {
			CompletableFuture.allOf(taxResultList.toArray(new CompletableFuture[0])).join();
			try {
				processPdfResult(taxResultList, indexingFieldList, totalSize, batchId, lastXmlFileBatch,
						pdfBatchDirectory, txfBatchDirectory, uniqueDocIdAcctMap, fileNameTaxDetailsMap);
			} catch (TechException e) {
				LOGGER.error("Exception occurred while processing taxdocs xml file and generating pdf:", e);
				throw new TechException(-10000, e.getMessage(),
						"Error ooccurred while processing XML and generating PDF", e);
			}
		}
	}

	private TaxIndex populateTaxIndex(TaxParserResponse taxParserResponse) {
		// TODO Auto-generated method stub
		return null;
	}

	private Path createBatchDirectory(int batchCounter, TaxParserResponse taxParserResponse, String outputFileType)
			throws IOException {
		int docType = 0;

		if (TaxDocsConstants.TAX_DOC_TYPE_1099INT.equals(taxParserResponse.getDocType())) {
			docType = 1;
		} else if (TaxDocsConstants.TAX_DOC_TYPE_1099R.equals(taxParserResponse.getDocType())) {
			docType = 2;
		} else if (TaxDocsConstants.TAX_DOC_TYPE_5498.equals(taxParserResponse.getDocType())) {
			docType = 3;
		}

		String formattedBatchCounter = String.format("%04d", batchCounter);
		String taxDate = taxParserResponse.getTaxYear() + TaxDocsConstants.TAX_MONTH_DATE;
		String documentType = outputFileType == TaxDocsConstants.TXF ? TaxDocsConstants.DOC_TYPE_TXF
				: TaxDocsConstants.DOC_TYPE_PDF;
		Path batchDir = Paths
				.get(tempDir,
						String.format("%s%s.%s%s.%s.%s.%s%d%s", TaxDocsConstants.TAX_BATCH_FOLDER_PREFIX, documentType,
								TaxDocsConstants.TAX_BATCH_FOLDER_PREFIX_2,
								documentType.equals(TaxDocsConstants.DOC_TYPE_PDF) ? TaxDocsConstants.PDF
										: documentType,
								TaxDocsConstants.TAX_BATCH_FOLDER_SUFFIX, taxDate, TaxDocsConstants.PKG_TAG, docType,
								formattedBatchCounter));
		createBatchDir(batchDir);
		return batchDir;
	}

	private void createBatchDir(Path batchDir) throws IOException {
		Files.createDirectories(batchDir);
	}

	private long processPdfResult(List<CompletableFuture<TaxResult>> taxResultList, List<TaxIndex> indexingFieldList,
			long totalSize, String batchId, Map<CompletableFuture<TaxResult>, String> lastXmlFileBatch,
			Path pdfBatchDirectory, Path txfBatchDirectory, Map<String, String> uniqueDocIdAcctMap,
			Map<String, TaxFilesDetailsVO> fileNameTaxDetailsMap) {

		for (CompletableFuture<TaxResult> pdfResult : taxResultList) {
			String pdfFileName = null;
			String txfFileName = null;
			String xmlFileName = null;

			try {
				TaxResult pdf = pdfResult.get();
				TaxIndex taxIndex = pdf.getTaxIndex();
				totalSize += pdf.getPdfFileSize();
				pdfFileName = pdf.getTaxIndex().getPdfFileName();
				txfFileName = pdf.getTaxIndex().getTxfFileName();

				// Retry Mechanism
				int attempts = 0;
				boolean success = false;
				while (attempts < maxRetryLimit && !success) {
					try {
						List<String> acctNumbersList = pdf.getTaxIndex().getAcctNumbList();
						xmlFileName = lastXmlFileBatch.get(pdfResult);
						Map<String, String> acctNumKeyAcctMap = taxDataFacade.fetchProfileData(acctNumbersList);
						taxIndex.setAcctNumbKeyAcctMap(acctNumKeyAcctMap);
						getUniqueDocId(pdf.getTaxIndex(), acctNumKeyAcctMap, uniqueDocIdAcctMap);
						taxDataFacade.insertTaxAuditRecord(pdf, xmlFileName, batchId,
								TaxDocsConstants.STATUS_CONV_COMPLETED, new ArrayList<>(acctNumKeyAcctMap.values()),
								uniqueDocIdAcctMap, fileNameTaxDetailsMap.get(xmlFileName));
						success = true;
						indexingFieldList.add(taxIndex);
						documentType = taxIndex.getDocType();
					} catch (Exception e) {
						attempts++;
						LOGGER.warn("Attempt " + attempts + " failed for insertTaxAuditRecord. Retrying...");
						if (attempts == maxRetryLimit) {
							LOGGER.error("Retry limit is exceeded to process tax doc pdf result", e);
							throw new TechException(-100013, e.getMessage(),
									"Retry limit is exceeded to process tax doc pdf result", e);
						}
					}
				}
			} catch (Exception e1) {
				LOGGER.error("Failed to process tax docs pdf results", e1);
				cleanupFilesForFailedProcessing(tempDir + pdfBatchDirectory.getFileName(), pdfFileName);
				cleanupFilesForFailedProcessing(tempDir + txfBatchDirectory.getFileName(), txfFileName);
				taxDataFacade.updateTaxFileDetailsStatus(xmlFileName, TaxDocsConstants.STATUS_NEW,
						fileNameTaxDetailsMap.get(xmlFileName).getId());
				throw new TechException(-10001, e1.getMessage(), "Failed to process tax docs pdf result!", e1);
			}
		}
		return totalSize;
	}

	private void cleanupFilesForFailedProcessing(String string, String pdfFileName) {
		Path filePath = Paths.get(tempDir, pdfFileName);
		try {

		} catch (Exception e) {
			LOGGER.error("Error occurred while deleting file post getting exception while Processing futures: (}",
					filePath);
			throw new TechException(-10001, e.getMessage(),
					"Failed to delete file post getting exception while processing futures:" + pdfFileName, e);
		}
	}

	private void finalizeBatch(Path pdfBatchDirectory, Path txfBatchDirectory, List<TaxIndex> indexingFieldList,
			Map<CompletableFuture<TaxResult>, String> lastXmlFileBatch, Map<String, String> uniqueDocIdAcctMap,
			String batchId) {

		taxIndexGenerator.generateIndexFile(pdfBatchDirectory, indexingFieldList, TaxDocsConstants.PDF,
				uniqueDocIdAcctMap);
		if (!TaxDocsConstants.TAX_DOC_TYPE_5498.equals(documentType)) {
			taxIndexGenerator.generateIndexFile(txfBatchDirectory, indexingFieldList, TaxDocsConstants.TXF,
					uniqueDocIdAcctMap);
		}
		taxPdfZipHandler.zipDirectory(pdfBatchDirectory.toAbsolutePath().toString());
		if (!TaxDocsConstants.TAX_DOC_TYPE_5498.equals(documentType)) {
			taxPdfZipHandler.zipDirectory(txfBatchDirectory.toAbsolutePath().toString());
		}
		String pdfZipFileName = pdfBatchDirectory.getFileName().toString() + TaxDocsConstants.ZIP_EXTENSION;
		String txfZipFileName = txfBatchDirectory.getFileName().toString() + TaxDocsConstants.ZIP_EXTENSION;
		try {
			for (Map.Entry<CompletableFuture<TaxResult>, String> entry : lastXmlFileBatch.entrySet()) {
				TaxResult taxResult;
				taxResult = entry.getKey().get();
				taxDataFacade.updateZipFileAuditRecord(pdfBatchDirectory, txfBatchDirectory, entry.getValue(),
						taxResult.getTaxIndex(), batchId);
			}
			if (TaxDocsConstants.STATUS_CONV_PROCESS.equals(auditUpdateFlag)) {
				for (Map.Entry<TaxIndex, TaxDocsConvAuditVO> entry : lastUpdatedIndexes.entrySet()) {
					TaxIndex taxIndex = entry.getKey();
					TaxDocsConvAuditVO taxDocsConvAuditV0 = entry.getValue();
					taxDataFacade.updateZipFileAuditRecord(pdfBatchDirectory, txfBatchDirectory,
							taxDocsConvAuditV0.getInputFileName(), taxIndex, batchId);
				}
				auditUpdateFlag = TaxDocsConstants.STATUS_CONV_COMPLETED;
			}

			if (TaxDocsConstants.STATUS_CONV_COMPLETED.equals(auditUpdateFlag)) {
				taxDataFacade.insertTax0nDemandTransferRecord(pdfZipFileName, batchId, TaxDocsConstants.STATUS_NEW,
						pdfCounter, totalSize);
				if (!TaxDocsConstants.TAX_DOC_TYPE_5498.equals(documentType)) {
					taxDataFacade.insertTax0nDemandTransferRecord(txfZipFileName, batchId, TaxDocsConstants.STATUS_NEW,
							pdfCounter, totalSize);
				}
			}
		} catch (Exception e) {
			LOGGER.error("Failed to process tax docs results", e);
			throw new TechException(-100019, e.getMessage(), "Failed to process tax docs results", e);
		}
		lastXmlFileBatch.clear();
	}

	private void getUniqueDocId(TaxIndex taxIndex, Map<String, String> acctNumKeyAcctMap,
			Map<String, String> uniqueDocIdAcctMap) {

		for (Map.Entry<String, String> entry : acctNumKeyAcctMap.entrySet()) {
			String acctNumb = entry.getKey();
			String uniqueKey = acctNumb + taxIndex.getDocType() + TaxDocsConstants.PDF + taxIndex.getTaxYear()
					+ taxIndex.getCorrections();
			uniqueDocIdAcctMap.put(acctNumb, uniqueKey);
		}
	}

	private List<Path> initializeBatchCounters(List<TaxDocsConvAuditVO> lastModifiedAuditRecords,
			Map<String, String> parameters, List<TaxIndex> indexingFieldList) {

		Path pdfBatchDirectory = null;
		Path txfBatchDirectory = null;
		List<Path> pdfAndTxfBatchDirList = new ArrayList<>();

		try {
			try (Stream<Path> tempDirStream = Files.list(Paths.get(tempDir))) {
				pdfBatchCount = (int) tempDirStream.filter(Files::isDirectory).count();
			}

			Path lastModifiedPdfBatch;
			try (Stream<Path> pdfBatchStream = Files.list(Paths.get(tempDir))) {
				lastModifiedPdfBatch = pdfBatchStream
						.filter(path -> path.getFileName().toString().contains(TaxDocsConstants.DOC_TYPE_PDF))
						.max(Comparator.comparing(p -> p.toFile().lastModified())).orElse(null);
			}

			Path lastModifiedTxfBatch;
			try (Stream<Path> txfBatchStream = Files.list(Paths.get(tempDir))) {
				lastModifiedTxfBatch = txfBatchStream
						.filter(path -> path.getFileName().toString().contains(TaxDocsConstants.DOC_TYPE_TXF))
						.max(Comparator.comparing(p -> p.toFile().lastModified())).orElse(null);
			}
			if (lastModifiedPdfBatch != null) {
				try (Stream<Path> pdfCountstream = Files.list(lastModifiedPdfBatch)) {
					pdfCounter = (int) pdfCountstream
							.filter(path -> path.toString().endsWith(TaxDocsConstants.PDF_EXTENSION)).count();
				}
				boolean zipExists;
				try (Stream<Path> zipCheckStream = Files.list(Paths.get(targetDir))) {
					zipExists = zipCheckStream.anyMatch(path -> path.getFileName().toString()
							.equals(lastModifiedPdfBatch.getFileName().toString() + TaxDocsConstants.ZIP_EXTENSION));
				}
				if (!zipExists) {
					pdfBatchDirectory = lastModifiedPdfBatch;
					txfBatchDirectory = lastModifiedTxfBatch;
					try (Stream<Path> sizeStream = Files.list(lastModifiedPdfBatch)) {
						totalSize += sizeStream.filter(path -> path.toString().endsWith(TaxDocsConstants.PDF_EXTENSION))
								.mapToLong(path -> path.toFile().length()).sum();
					}
				} else {
					totalSize = 0;
					pdfCounter = 0;
				}
			} else {
				totalSize = 0;
				pdfCounter = 0;
			}
			pdfAndTxfBatchDirList.add(pdfBatchDirectory);
			pdfAndTxfBatchDirList.add(txfBatchDirectory);
		} catch (Exception e) {
			e.printStackTrace();
		}
		return pdfAndTxfBatchDirList;
	}

	private int readMaxNumberOfPdf(Map<String, String> parameters) {
		if (parameters.containsKey(TaxDocsConstants.MAX_NUMBER_OF_PDF))
			return Integer.parseInt(parameters.get(TaxDocsConstants.OUTPUT_ZIP_FILE_SIZE));
		return maxNumberOfPdf;
	}

	private Long readMaxOutputZipFileSize(Map<String, String> parameters) {
		if (parameters.containsKey(TaxDocsConstants.OUTPUT_ZIP_FILE_SIZE))
			return Long.valueOf(parameters.get(TaxDocsConstants.OUTPUT_ZIP_FILE_SIZE));
		return outputZipFileSize;
	}
}
