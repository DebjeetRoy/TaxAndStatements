package com.dev.multithreading.bankTaxDocs.impl;

import java.sql.Timestamp;
import java.util.Date;
import java.util.List;

import lombok.Data;

@Data
public class TaxDocsConvAuditVO {
	private String inputFileName;
	private String srcFileName;
	private String taxYear;
	private String docType;
	private String ssn;
	private String corrections;
	private List<String> acctNumList;
	private List<String> keyAcctList;
	private String docFormat;
	private String outputFileName;
	private String targetZipFileName;
	private String uniqueDocId;
	private String status;
	private Date execDate;
	private String batchId;
	private String zipFileStatus;
	private Timestamp createTimestamp;
	private Timestamp updateTimestamp;
}
