package com.dev.multithreading.bankTaxDocs.impl;

import java.util.List;
import java.util.Map;

import lombok.Data;

@Data
public class TaxIndex {
	private String ssn;
	private String taxYear;
	private String corrections;
	private String pdfFileName;
	private String txfFileName;
	private String docFormat;
	private String docType;
	private String docLoadDate;
	private String keyAcct;
	private List<String> acctNumbList;
	private Map<String, String> acctNumbKeyAcctMap;
}
