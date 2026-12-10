package com.github.zhangfuxing.office.libreoffice;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * {@link LibreOfficeInputFilter} 单元测试
 *
 * @author 张福兴
 * @date 2026/12/10
 */
public class LibreOfficeInputFilterTest {

	@Test
	public void testFilterSpec() {
		assertEquals("Text - txt - csv (StarCalc):44,34,76,1", LibreOfficeInputFilter.CSV.filterSpec());
		assertEquals("Text - txt - csv (StarCalc):59,34,76,1", LibreOfficeInputFilter.CSV_SEMICOLON.filterSpec());
		assertEquals("Text - txt - csv (StarCalc):9,34,76,1", LibreOfficeInputFilter.TSV.filterSpec());
	}

	@Test
	public void testFilterParts() {
		assertEquals("csv", LibreOfficeInputFilter.CSV.getExtension());
		assertEquals("tsv", LibreOfficeInputFilter.TSV.getExtension());
		assertEquals("Text - txt - csv (StarCalc)", LibreOfficeInputFilter.CSV.getFilterName());
		assertEquals("44,34,76,1", LibreOfficeInputFilter.CSV.getFilterOptions());
		assertEquals("分号分隔，双引号包裹，UTF-8", LibreOfficeInputFilter.CSV_SEMICOLON.getDescription());
	}

	@Test
	public void testDefaults() {
		assertEquals(List.of(LibreOfficeInputFilter.CSV, LibreOfficeInputFilter.TSV),
				LibreOfficeInputFilter.defaults());
	}

	@Test
	public void testOfExtension() {
		assertSame(LibreOfficeInputFilter.CSV, LibreOfficeInputFilter.ofExtension("csv"));
		assertSame(LibreOfficeInputFilter.CSV, LibreOfficeInputFilter.ofExtension(" CSV "));
		assertSame(LibreOfficeInputFilter.CSV, LibreOfficeInputFilter.ofExtension(".csv"));
		assertSame(LibreOfficeInputFilter.TSV, LibreOfficeInputFilter.ofExtension("tsv"));
		assertNull(LibreOfficeInputFilter.ofExtension("docx"));
		assertNull(LibreOfficeInputFilter.ofExtension(null));
		assertNull(LibreOfficeInputFilter.ofExtension(" "));
	}
}
