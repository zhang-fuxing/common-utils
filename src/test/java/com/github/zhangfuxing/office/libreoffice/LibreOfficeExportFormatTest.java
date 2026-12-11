package com.github.zhangfuxing.office.libreoffice;

import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link LibreOfficeExportFormat} 单元测试
 *
 * @author 张福兴
 * @date 2026/12/10
 */
public class LibreOfficeExportFormatTest {

	@Test
	public void testArgument() {
		assertEquals("pdf", LibreOfficeExportFormat.PDF.argument());
		assertEquals("html", LibreOfficeExportFormat.HTML.argument());
		assertEquals("doc:MS Word 97", LibreOfficeExportFormat.DOC.argument());
		assertEquals("docx:MS Word 2007 XML", LibreOfficeExportFormat.DOCX.argument());
		assertEquals("xls:MS Excel 97", LibreOfficeExportFormat.XLS.argument());
		assertEquals("xlsx:Calc MS Excel 2007 XML", LibreOfficeExportFormat.XLSX.argument());
		assertEquals("ppt:MS PowerPoint 97", LibreOfficeExportFormat.PPT.argument());
		assertEquals("pptx:Impress MS PowerPoint 2007 XML", LibreOfficeExportFormat.PPTX.argument());
		assertEquals("odt:writer8", LibreOfficeExportFormat.ODT.argument());
		assertEquals("ods:calc8", LibreOfficeExportFormat.ODS.argument());
		assertEquals("odp:impress8", LibreOfficeExportFormat.ODP.argument());
		assertEquals("rtf:Rich Text Format", LibreOfficeExportFormat.RTF.argument());
		assertEquals("txt:Text (encoded):UTF8", LibreOfficeExportFormat.TXT.argument());
	}

	@Test
	public void testFilterParts() {
		assertNull(LibreOfficeExportFormat.PDF.getFilterName());
		assertEquals("pdf", LibreOfficeExportFormat.PDF.getFormat());
		assertEquals("MS Word 2007 XML", LibreOfficeExportFormat.DOCX.getFilterName());
		assertNull(LibreOfficeExportFormat.DOCX.getFilterOptions());
		assertEquals("UTF8", LibreOfficeExportFormat.TXT.getFilterOptions());
		assertEquals("Excel 2007+ 工作簿", LibreOfficeExportFormat.XLSX.getDescription());
	}

	@Test
	public void testOfFormat() {
		assertEquals(LibreOfficeExportFormat.PDF, LibreOfficeExportFormat.ofFormat("pdf"));
		assertEquals(LibreOfficeExportFormat.PDF, LibreOfficeExportFormat.ofFormat(" PDF "));
		assertEquals(LibreOfficeExportFormat.PDF, LibreOfficeExportFormat.ofFormat("pdf:writer_pdf_Export"));
		assertEquals(LibreOfficeExportFormat.DOCX, LibreOfficeExportFormat.ofFormat("DOCX:MS Word 2007 XML"));
		assertEquals(LibreOfficeExportFormat.HTML, LibreOfficeExportFormat.ofFormat("html"));
		assertEquals(LibreOfficeExportFormat.HTML, LibreOfficeExportFormat.ofFormat("html:HTML (StarCalc)"));
		assertNull(LibreOfficeExportFormat.ofFormat(""));
		assertNull(LibreOfficeExportFormat.ofFormat(null));
	}

	@Test
	public void testIsSupportedBy() {
		assertTrue(LibreOfficeExportFormat.PDF.isSupportedBy(LibreOfficeDocumentType.WRITER));
		assertTrue(LibreOfficeExportFormat.PDF.isSupportedBy(LibreOfficeDocumentType.CALC));
		assertTrue(LibreOfficeExportFormat.PDF.isSupportedBy(LibreOfficeDocumentType.DRAW));
		assertTrue(LibreOfficeExportFormat.DOCX.isSupportedBy(LibreOfficeDocumentType.WRITER));
		assertFalse(LibreOfficeExportFormat.DOCX.isSupportedBy(LibreOfficeDocumentType.CALC));
		assertTrue(LibreOfficeExportFormat.HTML.isSupportedBy(LibreOfficeDocumentType.WRITER));
		assertTrue(LibreOfficeExportFormat.HTML.isSupportedBy(LibreOfficeDocumentType.CALC));
		assertFalse(LibreOfficeExportFormat.HTML.isSupportedBy(LibreOfficeDocumentType.IMPRESS));
	}

	@Test
	public void testDocumentType() {
		assertNull(LibreOfficeExportFormat.PDF.getDocumentType());
		assertEquals(LibreOfficeDocumentType.WRITER, LibreOfficeExportFormat.DOCX.getDocumentType());
		assertEquals(LibreOfficeDocumentType.CALC, LibreOfficeExportFormat.XLSX.getDocumentType());
		assertEquals(LibreOfficeDocumentType.IMPRESS, LibreOfficeExportFormat.PPTX.getDocumentType());
		assertNull(LibreOfficeExportFormat.HTML.getDocumentType());
		assertEquals(Set.of(LibreOfficeDocumentType.WRITER, LibreOfficeDocumentType.CALC),
				LibreOfficeExportFormat.HTML.getDocumentTypes());
		assertTrue(LibreOfficeExportFormat.PDF.getDocumentTypes().isEmpty());
	}
}
