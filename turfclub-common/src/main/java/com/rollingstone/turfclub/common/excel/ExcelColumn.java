package com.rollingstone.turfclub.common.excel;

import java.util.function.Function;

/**
 * One column of an Excel export.
 * {@code ExcelColumn.of("Code", LegalEntity::getCode)}
 */
public record ExcelColumn<T>(String header, Function<T, ?> extractor, int widthChars) {

    public static <T> ExcelColumn<T> of(String header, Function<T, ?> extractor) {
        return new ExcelColumn<>(header, extractor, Math.max(12, Math.min(60, header.length() + 6)));
    }

    public static <T> ExcelColumn<T> of(String header, Function<T, ?> extractor, int widthChars) {
        return new ExcelColumn<>(header, extractor, widthChars);
    }
}
