package com.dev.multithreading.bankTaxDocs.impl;

import java.nio.file.Path;

import lombok.Data;

@Data
public class Taxesult {
	private Path pdfPath;
	private long pdfFileSize;
	private TaxIndex taxIndex;
	private Path txfPath;
	private long txfFileSize;
}
