package com.dev.multithreading.bankTaxDocs.impl;

import java.sql.Timestamp;
import java.util.Date;

import lombok.Data;

@Data
public class TaxFilesDetailsVO {
	private Integer id;
	private String srcFileName;
	private String fileName;
	private String xmlContent;
	private Date stmtDate;
	private String status;
	private Date execDate;
	private Timestamp createTimeStamp;
	private Timestamp updateTimeStamp;
	private String batchId;
}
