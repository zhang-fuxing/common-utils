package com.github.zhangfuxing.office.libreoffice;

import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link LibreOfficeDocumentType} 单元测试
 *
 * @author 张福兴
 * @date 2026/12/10
 */
public class LibreOfficeDocumentTypeTest {

	@Test
	public void testOfExtension() {
		assertEquals(LibreOfficeDocumentType.WRITER, LibreOfficeDocumentType.ofExtension("docx"));
		assertEquals(LibreOfficeDocumentType.WRITER, LibreOfficeDocumentType.ofExtension(".DOC"));
		assertEquals(LibreOfficeDocumentType.CALC, LibreOfficeDocumentType.ofExtension("XLSX"));
		assertEquals(LibreOfficeDocumentType.CALC, LibreOfficeDocumentType.ofExtension("csv"));
		assertEquals(LibreOfficeDocumentType.IMPRESS, LibreOfficeDocumentType.ofExtension("pptx"));
		assertEquals(LibreOfficeDocumentType.DRAW, LibreOfficeDocumentType.ofExtension("pdf"));
		assertEquals(LibreOfficeDocumentType.UNKNOWN, LibreOfficeDocumentType.ofExtension("exe"));
		assertEquals(LibreOfficeDocumentType.UNKNOWN, LibreOfficeDocumentType.ofExtension(""));
		assertEquals(LibreOfficeDocumentType.UNKNOWN, LibreOfficeDocumentType.ofExtension(null));
	}

	@Test
	public void testOfFileName() {
		assertEquals(LibreOfficeDocumentType.WRITER, LibreOfficeDocumentType.ofFileName("report.docx"));
		assertEquals(LibreOfficeDocumentType.CALC, LibreOfficeDocumentType.ofFileName("/data/tmp/报表.XLSX"));
		assertEquals(LibreOfficeDocumentType.DRAW, LibreOfficeDocumentType.ofFileName("扫描件.pdf"));
		assertEquals(LibreOfficeDocumentType.UNKNOWN, LibreOfficeDocumentType.ofFileName("no-extension"));
		assertEquals(LibreOfficeDocumentType.UNKNOWN, LibreOfficeDocumentType.ofFileName("trailing."));
		assertEquals(LibreOfficeDocumentType.UNKNOWN, LibreOfficeDocumentType.ofFileName(null));
	}

	@Test
	public void testSupports() {
		assertTrue(LibreOfficeDocumentType.WRITER.supports(LibreOfficeExportFormat.DOCX));
		assertTrue(LibreOfficeDocumentType.WRITER.supports(LibreOfficeExportFormat.PDF));
		assertTrue(LibreOfficeDocumentType.WRITER.supports(LibreOfficeExportFormat.HTML));
		assertFalse(LibreOfficeDocumentType.WRITER.supports(LibreOfficeExportFormat.XLSX));

		assertTrue(LibreOfficeDocumentType.CALC.supports(LibreOfficeExportFormat.XLS));
		assertTrue(LibreOfficeDocumentType.CALC.supports(LibreOfficeExportFormat.HTML));
		assertFalse(LibreOfficeDocumentType.CALC.supports(LibreOfficeExportFormat.DOC));

		assertTrue(LibreOfficeDocumentType.IMPRESS.supports(LibreOfficeExportFormat.PPTX));
		assertFalse(LibreOfficeDocumentType.IMPRESS.supports(LibreOfficeExportFormat.ODS));
		// Impress 的 HTML 导出走 impress_html_Export，通用写法选不中，枚举不收录
		assertFalse(LibreOfficeDocumentType.IMPRESS.supports(LibreOfficeExportFormat.HTML));

		// PDF 在 LibreOffice 里按 Draw 打开，只能再导出 PDF 或图形格式
		assertTrue(LibreOfficeDocumentType.DRAW.supports(LibreOfficeExportFormat.PDF));
		assertFalse(LibreOfficeDocumentType.DRAW.supports(LibreOfficeExportFormat.DOCX));
	}

	@Test
	public void testSupportedFormats() {
		assertEquals("PDF、HTML、XLS、XLSX、ODS", LibreOfficeDocumentType.CALC.supportedFormats());
		assertEquals("PDF、HTML、DOC、DOCX、ODT、RTF、TXT", LibreOfficeDocumentType.WRITER.supportedFormats());
		assertEquals("PDF", LibreOfficeDocumentType.DRAW.supportedFormats());
		assertEquals("无", LibreOfficeDocumentType.UNKNOWN.supportedFormats());
	}

	@Test
	public void testDocumentTypeOfFormat() {
		assertNull(LibreOfficeExportFormat.PDF.getDocumentType());
		assertEquals(LibreOfficeDocumentType.WRITER, LibreOfficeExportFormat.DOCX.getDocumentType());
		assertEquals(LibreOfficeDocumentType.CALC, LibreOfficeExportFormat.XLSX.getDocumentType());
		assertEquals(LibreOfficeDocumentType.IMPRESS, LibreOfficeExportFormat.PPTX.getDocumentType());
		// 多模块格式没有单一 documentType
		assertNull(LibreOfficeExportFormat.HTML.getDocumentType());
		assertEquals(Set.of(LibreOfficeDocumentType.WRITER, LibreOfficeDocumentType.CALC),
				LibreOfficeExportFormat.HTML.getDocumentTypes());
	}
}
