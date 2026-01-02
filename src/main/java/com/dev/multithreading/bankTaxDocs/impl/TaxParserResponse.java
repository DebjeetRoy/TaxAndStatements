package com.dev.multithreading.bankTaxDocs.impl;

import java.util.List;

import lombok.Data;

@Data
public class TaxParserResponse {
	private StringBuilder taxStatement;
	private boolean ssnTag;
	private boolean taxYearTag;
	private boolean correctionsTag;
	private boolean acctNumTag;
	private boolean planNumTag;
	private String ssn;
	private String taxYear;
	private String corrections;
	private List<String> acctsList;
	private String docType;
}
