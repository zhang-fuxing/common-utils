package com.github.zhangfuxing.office.libreoffice;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link MergeableLibreOfficeClient} 单元测试
 *
 * @author 张福兴
 * @date 2026/12/10
 */
public class MergeableLibreOfficeClientTest {

	private static final String MISSING_EXECUTABLE = "target/not-exists-soffice";

	@Test
	public void testDelegateForwarded() {
		LibreOfficeClient delegate = LibreOfficeClient.builder().executable(MISSING_EXECUTABLE).build();
		MergeableLibreOfficeClient client = new MergeableLibreOfficeClient(delegate);

		assertSame(delegate, client.getDelegate());
		assertFalse(client.isAvailable());
		assertEquals(delegate.getExecutable(), client.getExecutable());
		assertEquals(delegate.getTimeout(), client.getTimeout());
		assertEquals(delegate.getMaxConcurrency(), client.getMaxConcurrency());
	}

	@Test
	public void testArgumentValidation() {
		LibreOfficeClient delegate = LibreOfficeClient.builder().executable(MISSING_EXECUTABLE).build();
		MergeableLibreOfficeClient client = new MergeableLibreOfficeClient(delegate);

		assertThrows(IllegalArgumentException.class, () -> new MergeableLibreOfficeClient(null));
		assertThrows(IllegalArgumentException.class,
				() -> client.mergeToPdf(Collections.emptyList(), Paths.get("target/a.pdf")));
		assertThrows(IllegalArgumentException.class,
				() -> client.mergeToPdf((List<Path>) null, Paths.get("target/a.pdf")));
		assertThrows(IllegalArgumentException.class,
				() -> client.mergeToPdf(List.of(Paths.get("target/not-exists.docx")), Paths.get("target/a.pdf")));
		assertThrows(IllegalArgumentException.class,
				() -> client.mergeToPdf(List.of(Paths.get("target/not-exists.docx")), (Path) null));
		assertThrows(IllegalArgumentException.class,
				() -> client.mergeToPdf(Collections.singletonList(null), Paths.get("target/a.pdf")));
		assertThrows(IllegalArgumentException.class,
				() -> client.mergeToPdf(List.of(Paths.get("target")), Paths.get("target/a.pdf")));
	}

	@Test
	public void testCloseClosesDelegate() {
		LibreOfficeClient delegate = LibreOfficeClient.builder().executable(MISSING_EXECUTABLE).build();
		MergeableLibreOfficeClient client = new MergeableLibreOfficeClient(delegate);
		client.close();

		assertThrows(IllegalStateException.class,
				() -> client.convertToPdf("hello".getBytes(StandardCharsets.UTF_8), "a.docx", new ByteArrayOutputStream()));
	}

	@Test
	public void testMergePdfOnlyKeepsOrderAndPageSize() throws IOException {
		Path first = createPdf(1, PDRectangle.A4);
		Path second = createPdf(2, PDRectangle.LETTER);
		Path target = Files.createTempFile("common-utils-target-", ".pdf");

		try (MergeableLibreOfficeClient client = new MergeableLibreOfficeClient(
				LibreOfficeClient.builder().executable(MISSING_EXECUTABLE).build())) {
			client.mergeToPdf(Arrays.asList(first, second), target);

			try (PDDocument document = Loader.loadPDF(target.toFile())) {
				assertEquals(3, document.getNumberOfPages());
				assertEquals(PDRectangle.A4.getWidth(), document.getPage(0).getMediaBox().getWidth(), 0.5);
				assertEquals(PDRectangle.LETTER.getWidth(), document.getPage(1).getMediaBox().getWidth(), 0.5);
				assertEquals(PDRectangle.LETTER.getWidth(), document.getPage(2).getMediaBox().getWidth(), 0.5);
			}
		} finally {
			LibreOfficeClient.deleteQuietly(first);
			LibreOfficeClient.deleteQuietly(second);
			LibreOfficeClient.deleteQuietly(target);
		}
	}

	@Test
	public void testMergeToBytesAndStream() throws IOException {
		Path first = createPdf(1, PDRectangle.A4);
		Path second = createPdf(1, PDRectangle.A4);

		try (MergeableLibreOfficeClient client = new MergeableLibreOfficeClient(
				LibreOfficeClient.builder().executable(MISSING_EXECUTABLE).build())) {
			byte[] content = client.mergeToPdf(List.of(first, second));
			assertTrue(content.length > 0);
			assertEquals("%PDF", new String(content, 0, 4, StandardCharsets.ISO_8859_1));

			ByteArrayOutputStream output = new ByteArrayOutputStream();
			client.mergeToPdf(List.of(first, second), output);
			assertTrue(output.size() > 0);
			assertEquals("%PDF", new String(output.toByteArray(), 0, 4, StandardCharsets.ISO_8859_1));
		} finally {
			LibreOfficeClient.deleteQuietly(first);
			LibreOfficeClient.deleteQuietly(second);
		}
	}

	@Test
	public void testMergeOfficeDocumentWithPdf() throws IOException {
		LibreOfficeClient delegate = LibreOfficeClient.create();
		Assumptions.assumeTrue(delegate.isAvailable(), "本机未安装 LibreOffice，跳过集成测试");

		Path text = Files.createTempFile("common-utils-merge-src-", ".txt");
		Path pdf = createPdf(2, PDRectangle.A4);
		Path target = Files.createTempFile("common-utils-merge-dst-", ".pdf");
		try {
			// 非 PDF 输入会先走一遍转换，用最简单的 txt 即可验证该分支
			Files.writeString(text, "merge test", StandardCharsets.UTF_8);

			try (MergeableLibreOfficeClient client = new MergeableLibreOfficeClient(delegate)) {
				client.mergeToPdf(Arrays.asList(text, pdf), target);
				assertTrue(Files.size(target) > 0);

				try (PDDocument document = Loader.loadPDF(target.toFile())) {
					assertEquals(3, document.getNumberOfPages());
				}
			}
		} finally {
			LibreOfficeClient.deleteQuietly(text);
			LibreOfficeClient.deleteQuietly(pdf);
			LibreOfficeClient.deleteQuietly(target);
		}
	}

	@Test
	public void testCreateFactories() {
		try (MergeableLibreOfficeClient client = MergeableLibreOfficeClient.create(MISSING_EXECUTABLE)) {
			assertNotNull(client.getDelegate());
			assertFalse(client.isAvailable());
		}
	}

	private static Path createPdf(int pages, PDRectangle size) throws IOException {
		Path file = Files.createTempFile("common-utils-pdf-", ".pdf");
		try (PDDocument document = new PDDocument()) {
			for (int i = 0; i < pages; i++) {
				document.addPage(new PDPage(size));
			}
			document.save(file.toFile());
		}
		return file;
	}
}
