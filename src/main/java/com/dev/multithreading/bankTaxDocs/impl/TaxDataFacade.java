package com.dev.multithreading.bankTaxDocs.impl;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public class TaxDataFacade {

	private final TaxFilesDetailsRepo taxFilesDetailsRepo;
	private final TaxDocsConvAuditRepo taxDocsConvAuditRepo;
	private final TaxProfileDataLoadRepo taxProfileDataLoadRepo;

	public TaxDataFacade(TaxFilesDetailsRepo taxFilesDetailsRepo, TaxDocsConvAuditRepo taxDocsConvAuditRepo,
			TaxProfileDataLoadRepo taxProfileDataLoadRepo) {
		this.taxFilesDetailsRepo = taxFilesDetailsRepo;
		this.taxDocsConvAuditRepo = taxDocsConvAuditRepo;
		this.taxProfileDataLoadRepo = taxProfileDataLoadRepo;
	}

	public void updateTaxFileDetailsStatus(String fileName, String status, Integer id) {
		taxFilesDetailsRepo.updateStatus(status, fileName, id);
	}

	public boolean shouldProcessFile(String fileName) {
		List<TaxDocsConvAuditVO> taxDocsConvAuditVOs = taxDocsConvAuditRepo.fetchDataByInputFileName(fileName);
		return taxDocsConvAuditVOs.stream()
				.noneMatch(taxDocsConvAudit -> taxDocsConvAudit.getOutputFileName().equalsIgnoreCase(fileName));
	}

	public Map<String, String> fetchProfileData(List<String> acctNumList) {
		return taxProfileDataLoadRepo.getKeyAcctFromAcctNum(acctNumList);
	}

	public void insertTaxAuditRecord(TaxResult pdf, String xmlFileName, String batchId, String statusConvCompleted,
			List<String> keyAcctList, Map<String, String> uniqueDocIdAcctMap, TaxFilesDetailsVO taxFilesDetailsVO) {
		TaxDocsConvAuditVO taxDocsConvAuditVO = new TaxDocsConvAuditVO();
		// Insert PDF file in DB(TAX_DOCS_CONV_AUDIT)
	}

	public void updateZipFileAuditRecord(Path pdfBatchDirectory, Path txfBatchDirectory, String inputFileName,
			TaxIndex taxIndex, String batchId) {
		// Update zip file audit record

	}

	public void insertTax0nDemandTransferRecord(String txfZipFileName, String batchId, String statusNew, int pdfCounter,
			long totalSize) {
		// Insert record in Tax on demand transfer Details table

	}
}
