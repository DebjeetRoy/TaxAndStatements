package com.dev.multithreading.bankTaxDocs.core.exception;

import lombok.Getter;

@Getter
public class TechException extends RuntimeException {

	private int errorCode;
	private String errorDetails;

	public TechException(int errorCode, String message, String errorDetails) {
		super(message);
		this.errorCode = errorCode;
		this.errorDetails = errorDetails;
	}

	public TechException(int errorCode, String message, String errorDetails, Throwable cause) {
		super(message, cause);
		this.errorCode = errorCode;
		this.errorDetails = errorDetails;
	}

}
