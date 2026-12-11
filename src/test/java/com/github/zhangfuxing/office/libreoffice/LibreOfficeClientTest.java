package com.github.zhangfuxing.office.libreoffice;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.DigestInputStream;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link LibreOfficeClient} 单元测试
 *
 * @author 张福兴
 * @date 2026/12/10
 */
public class LibreOfficeClientTest {

	private static final String MISSING_EXECUTABLE = "target/not-exists-soffice";

	@Test
	public void testNotAvailable() {
		LibreOfficeClient client = LibreOfficeClient.builder().executable(MISSING_EXECUTABLE).build();
		assertFalse(client.isAvailable());
		assertEquals(Paths.get(MISSING_EXECUTABLE), client.getExecutable());

		LibreOfficeException exception = assertThrows(LibreOfficeException.class,
				() -> client.convertToPdf("hello".getBytes(StandardCharsets.UTF_8), "a.docx", new ByteArrayOutputStream()));
		assertTrue(exception.getMessage().contains("LibreOffice"));
	}

	@Test
	public void testArgumentValidation() {
		LibreOfficeClient client = LibreOfficeClient.builder().executable(MISSING_EXECUTABLE).build();
		ByteArrayOutputStream output = new ByteArrayOutputStream();

		assertThrows(IllegalArgumentException.class,
				() -> client.convertToPdf((byte[]) null, "a.docx", output));
		assertThrows(IllegalArgumentException.class,
				() -> client.convertToPdf(new byte[0], " ", output));
		assertThrows(IllegalArgumentException.class,
				() -> client.convertToPdf(new byte[0], "no-extension", output));
		assertThrows(IllegalArgumentException.class,
				() -> client.convertToPdf(new byte[0], "a.docx", (OutputStream) null));
		assertThrows(IllegalArgumentException.class,
				() -> client.convert(new byte[0], "a.docx", "", output));
		assertThrows(IllegalArgumentException.class,
				() -> client.convert(new byte[0], "a.docx", "pdf/evil", output));
	}

	@Test
	public void testNormalizeFormat() {
		assertEquals("pdf", LibreOfficeClient.normalizeFormat("PDF"));
		assertEquals("pdf", LibreOfficeClient.normalizeFormat(" pdf "));
		assertEquals("pdf:writer_pdf_Export", LibreOfficeClient.normalizeFormat("PDF:writer_pdf_Export"));
		assertThrows(IllegalArgumentException.class, () -> LibreOfficeClient.normalizeFormat(null));
		assertThrows(IllegalArgumentException.class, () -> LibreOfficeClient.normalizeFormat(" "));
		assertThrows(IllegalArgumentException.class, () -> LibreOfficeClient.normalizeFormat(":filter"));
	}

	@Test
	public void testBuildCommand() {
		LibreOfficeClient client = LibreOfficeClient.builder()
				.executable(MISSING_EXECUTABLE)
				.timeout(30, TimeUnit.SECONDS)
				.build();

		List<String> command = client.buildCommand(Paths.get("soffice"), Paths.get("in/report.docx"),
				Paths.get("out"), "pdf", Paths.get("profile"));

		assertEquals("soffice", command.get(0));
		assertTrue(command.contains("--headless"));
		assertTrue(command.contains("--convert-to"));
		assertEquals("pdf", command.get(command.indexOf("--convert-to") + 1));
		assertEquals("out", command.get(command.indexOf("--outdir") + 1));
		assertEquals(Paths.get("in/report.docx").toString(), command.get(command.size() - 1));
		assertTrue(command.stream().anyMatch(arg -> arg.startsWith("-env:UserInstallation=file:")));
		assertTrue(command.stream().noneMatch(arg -> arg.startsWith("--infilter")));
	}

	@Test
	public void testCsvInputFilter() {
		LibreOfficeClient client = LibreOfficeClient.builder().executable(MISSING_EXECUTABLE).build();

		List<String> command = client.buildCommand(Paths.get("soffice"), Paths.get("in/data.csv"),
				Paths.get("out"), "pdf", Paths.get("profile"));

		assertTrue(command.contains("--infilter=Text - txt - csv (StarCalc):44,34,76,1"));
	}

	@Test
	public void testCustomInputFilter() {
		LibreOfficeClient client = LibreOfficeClient.builder()
				.executable(MISSING_EXECUTABLE)
				.inputFilter("txt", "Text (encoded):UTF8")
				.build();

		List<String> command = client.buildCommand(Paths.get("soffice"), Paths.get("in/note.txt"),
				Paths.get("out"), "pdf", Paths.get("profile"));

		assertTrue(command.contains("--infilter=Text (encoded):UTF8"));
	}

	@Test
	public void testEnumInputFilter() {
		LibreOfficeClient client = LibreOfficeClient.builder()
				.executable(MISSING_EXECUTABLE)
				.inputFilter(LibreOfficeInputFilter.CSV_SEMICOLON)
				.build();

		List<String> command = client.buildCommand(Paths.get("soffice"), Paths.get("in/data.csv"),
				Paths.get("out"), "pdf", Paths.get("profile"));

		assertTrue(command.contains("--infilter=Text - txt - csv (StarCalc):59,34,76,1"));
	}

	@Test
	public void testEnumInputFiltersVarargs() {
		LibreOfficeClient client = LibreOfficeClient.builder()
				.executable(MISSING_EXECUTABLE)
				.inputFilters(LibreOfficeInputFilter.CSV, LibreOfficeInputFilter.TSV)
				.build();

		assertTrue(client.buildCommand(Paths.get("soffice"), Paths.get("in/data.csv"),
				Paths.get("out"), "pdf", Paths.get("profile"))
				.contains("--infilter=Text - txt - csv (StarCalc):44,34,76,1"));
		assertTrue(client.buildCommand(Paths.get("soffice"), Paths.get("in/data.tsv"),
				Paths.get("out"), "pdf", Paths.get("profile"))
				.contains("--infilter=Text - txt - csv (StarCalc):9,34,76,1"));
		assertThrows(IllegalArgumentException.class,
				() -> LibreOfficeClient.builder().inputFilter((LibreOfficeInputFilter) null));
		assertThrows(IllegalArgumentException.class,
				() -> LibreOfficeClient.builder().inputFilters((LibreOfficeInputFilter[]) null));
	}

	@Test
	public void testBuildersValidateArguments() {
		assertThrows(IllegalArgumentException.class,
				() -> LibreOfficeClient.builder().maxConcurrency(0));
		assertThrows(IllegalArgumentException.class,
				() -> LibreOfficeClient.builder().timeout(null));
		assertThrows(IllegalArgumentException.class,
				() -> LibreOfficeClient.builder().tempDirectory(null));
		assertThrows(IllegalArgumentException.class,
				() -> LibreOfficeClient.builder().inputFilter("", "x"));
	}

	@Test
	public void testCloseIsIdempotent() {
		LibreOfficeClient client = LibreOfficeClient.builder().executable(MISSING_EXECUTABLE).build();
		client.close();
		client.close();
		assertThrows(IllegalStateException.class,
				() -> client.convertToPdf(new byte[0], "a.docx", new ByteArrayOutputStream()));
	}

	@Test
	public void testConvertInputStream() {
		LibreOfficeClient client = LibreOfficeClient.builder().executable(MISSING_EXECUTABLE).build();
		assertThrows(LibreOfficeException.class, () -> client.convertToPdf(
				new ByteArrayInputStream(new byte[0]), "a.docx", new ByteArrayOutputStream()));
	}

	@Test
	public void testConvertDocxToPdf() throws IOException {
		LibreOfficeClient client = LibreOfficeClient.create();
		Assumptions.assumeTrue(client.isAvailable(), "本机未安装 LibreOffice，跳过集成测试");
		try {
			byte[] docx = minimalDocx("Hello LibreOffice");
			byte[] pdf = client.convertToPdf(docx, "sample.docx");

			assertNotNull(pdf);
			assertTrue(pdf.length > 0);
			assertEquals("%PDF", new String(pdf, 0, 4, StandardCharsets.US_ASCII));

			// 文件到文件
			Path source = Files.createTempFile("common-utils-libreoffice-", ".docx");
			Path target = Files.createTempFile("common-utils-libreoffice-", ".pdf");
			try {
				Files.write(source, docx);
				client.convertToPdf(source.toFile(), target.toFile());
				assertTrue(Files.size(target) > 0);
			} finally {
				Files.deleteIfExists(source);
				Files.deleteIfExists(target);
			}
		} finally {
			client.close();
		}
	}

	@Test
	public void testSourceValidation() {
		LibreOfficeClient client = LibreOfficeClient.builder().executable(MISSING_EXECUTABLE).build();
		ByteArrayOutputStream output = new ByteArrayOutputStream();

		assertThrows(IllegalArgumentException.class, () -> client.convertToPdf((Path) null, output));
		assertThrows(IllegalArgumentException.class, () -> client.convertToPdf((java.io.File) null, output));
		assertThrows(IllegalArgumentException.class,
				() -> client.convertToPdf(Paths.get("target/not-exists.docx"), output));
		assertThrows(IllegalArgumentException.class, () -> client.convertToPdf(Paths.get("target"), output));
	}

	@Test
	public void testCopyToStream() throws Exception {
		Path file = Files.createTempFile("common-utils-copy-", ".bin");
		try {
			byte[] chunk = new byte[8192];
			new Random(42).nextBytes(chunk);
			try (OutputStream out = Files.newOutputStream(file)) {
				for (int i = 0; i < 2048; i++) {
					out.write(chunk);
				}
			}
			assertEquals(16L * 1024 * 1024, Files.size(file));

			MessageDigest expected = MessageDigest.getInstance("SHA-256");
			try (InputStream in = new DigestInputStream(Files.newInputStream(file), expected)) {
				in.transferTo(OutputStream.nullOutputStream());
			}

			MessageDigest actual = MessageDigest.getInstance("SHA-256");
			TrackingOutputStream sink = new TrackingOutputStream(
					new DigestOutputStream(OutputStream.nullOutputStream(), actual));

			LibreOfficeClient.copyToStream(file, sink);

			assertArrayEquals(expected.digest(), actual.digest());
			assertFalse(sink.closed, "copyToStream 不应关闭输出流");
		} finally {
			Files.deleteIfExists(file);
		}
	}

	/**
	 * 记录是否被关闭的输出流
	 */
	private static final class TrackingOutputStream extends FilterOutputStream {

		private boolean closed;

		private TrackingOutputStream(OutputStream out) {
			super(out);
		}

		@Override
		public void write(byte[] b, int off, int len) throws IOException {
			out.write(b, off, len);
		}

		@Override
		public void close() throws IOException {
			closed = true;
			super.close();
		}
	}

	@Test
	public void testExportFormatNull() {
		LibreOfficeClient client = LibreOfficeClient.builder().executable(MISSING_EXECUTABLE).build();
		assertThrows(IllegalArgumentException.class,
				() -> client.convert(new byte[0], "a.docx", (LibreOfficeExportFormat) null));
		assertThrows(IllegalArgumentException.class,
				() -> client.convert(new byte[0], "a.docx", (LibreOfficeExportFormat) null, new ByteArrayOutputStream()));
	}

	@Test
	public void testExportOfficeFormats() throws IOException {
		LibreOfficeClient client = LibreOfficeClient.create();
		Assumptions.assumeTrue(client.isAvailable(), "本机未安装 LibreOffice，跳过集成测试");
		try {
			byte[] docx = minimalDocx("export");

			assertTrue(isZip(client.convert(docx, "sample.docx", LibreOfficeExportFormat.DOCX)), "docx 应输出 zip 包");
			assertTrue(isOle2(client.convert(docx, "sample.docx", LibreOfficeExportFormat.DOC)), "doc 应输出 OLE2 复合文档");
			assertTrue(isZip(client.convert(docx, "sample.docx", LibreOfficeExportFormat.ODT)), "odt 应输出 zip 包");

			byte[] rtf = client.convert(docx, "sample.docx", LibreOfficeExportFormat.RTF);
			assertTrue(new String(rtf, 0, Math.min(rtf.length, 5), StandardCharsets.US_ASCII).startsWith("{\\rtf"),
					"rtf 应以 {\\rtf 开头");

			byte[] pdf = client.convert(docx, "sample.docx", LibreOfficeExportFormat.PDF);
			assertEquals("%PDF", new String(pdf, 0, 4, StandardCharsets.US_ASCII));
		} finally {
			client.close();
		}
	}

	@Test
	public void testSpreadsheetFormats() throws IOException {
		LibreOfficeClient client = LibreOfficeClient.create();
		Assumptions.assumeTrue(client.isAvailable(), "本机未安装 LibreOffice，跳过集成测试");
		try {
			byte[] csv = "name,age\nzhang,18\n".getBytes(StandardCharsets.UTF_8);

			byte[] xlsx = client.convert(csv, "data.csv", LibreOfficeExportFormat.XLSX);
			assertTrue(isZip(xlsx), "xlsx 应输出 zip 包");

			// PDF 不指定过滤器，由 LibreOffice 按文档类型选 calc_pdf_Export
			byte[] pdf = client.convert(xlsx, "data.xlsx", LibreOfficeExportFormat.PDF);
			assertEquals("%PDF", new String(pdf, 0, 4, StandardCharsets.US_ASCII));
		} finally {
			client.close();
		}
	}

	private static boolean isZip(byte[] data) {
		return data.length > 1 && data[0] == 0x50 && data[1] == 0x4B;
	}

	private static boolean isOle2(byte[] data) {
		return data.length > 3 && (data[0] & 0xFF) == 0xD0 && (data[1] & 0xFF) == 0xCF
				&& data[2] == 0x11 && (data[3] & 0xFF) == 0xE0;
	}

	/**
	 * 构造一个最小可用的 docx 文件
	 */
	private static byte[] minimalDocx(String text) throws IOException {
		String contentTypes = """
				<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
				<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
				<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
				<Default Extension="xml" ContentType="application/xml"/>
				<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
				</Types>
				""";
		String relationships = """
				<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
				<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
				<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
				</Relationships>
				""";
		String document = """
				<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
				<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
				<w:body><w:p><w:r><w:t>%s</w:t></w:r></w:p></w:body>
				</w:document>
				""".formatted(text);

		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(out)) {
			putEntry(zip, "[Content_Types].xml", contentTypes);
			putEntry(zip, "_rels/.rels", relationships);
			putEntry(zip, "word/document.xml", document);
		}
		return out.toByteArray();
	}

	private static void putEntry(ZipOutputStream zip, String name, String content) throws IOException {
		zip.putNextEntry(new ZipEntry(name));
		zip.write(content.getBytes(StandardCharsets.UTF_8));
		zip.closeEntry();
	}

	@Test
	public void testProgressEventsOnFailure() {
		List<LibreOfficeProgressEvent> events = new ArrayList<>();
		LibreOfficeClient client = LibreOfficeClient.builder()
				.executable(MISSING_EXECUTABLE)
				.progressListener(events::add)
				.build();

		assertThrows(LibreOfficeException.class, () -> client.convertToPdf(
				"hello".getBytes(StandardCharsets.UTF_8), "a.docx", new ByteArrayOutputStream()));

		assertFalse(events.isEmpty());
		assertEquals(LibreOfficeProgressEvent.Stage.QUEUED, events.get(0).getStage());
		assertEquals("a.docx", events.get(0).getFileName());

		LibreOfficeProgressEvent last = events.get(events.size() - 1);
		assertEquals(LibreOfficeProgressEvent.Stage.FAILED, last.getStage());
		assertNotNull(last.getError());
		assertTrue(last.getElapsed().toNanos() >= 0);
	}

	@Test
	public void testProgressEventsOnSuccess() throws IOException {
		List<LibreOfficeProgressEvent> events = new ArrayList<>();
		LibreOfficeClient client = LibreOfficeClient.builder()
				.progressListener(events::add)
				.build();
		Assumptions.assumeTrue(client.isAvailable(), "本机未安装 LibreOffice，跳过集成测试");
		try {
			byte[] pdf = client.convertToPdf(minimalDocx("progress"), "progress.docx");
			assertTrue(pdf.length > 0);

			List<LibreOfficeProgressEvent.Stage> stages = events.stream()
					.map(LibreOfficeProgressEvent::getStage)
					.toList();
			assertEquals(LibreOfficeProgressEvent.Stage.QUEUED, stages.get(0));
			assertTrue(stages.contains(LibreOfficeProgressEvent.Stage.PREPARING));
			assertTrue(stages.contains(LibreOfficeProgressEvent.Stage.CONVERTING));
			assertEquals(LibreOfficeProgressEvent.Stage.COMPLETED, stages.get(stages.size() - 1));

			LibreOfficeProgressEvent last = events.get(events.size() - 1);
			assertTrue(last.getSourceBytes() > 0);
			assertTrue(last.getElapsed().toNanos() > 0);
		} finally {
			client.close();
		}
	}

	@Test
	public void testProgressListenerExceptionIgnored() throws IOException {
		LibreOfficeClient client = LibreOfficeClient.builder()
				.progressListener(event -> {
					throw new IllegalStateException("监听器自己炸了");
				})
				.build();
		Assumptions.assumeTrue(client.isAvailable(), "本机未安装 LibreOffice，跳过集成测试");
		try {
			byte[] pdf = client.convertToPdf(minimalDocx("boom"), "boom.docx");
			assertTrue(pdf.length > 0);
		} finally {
			client.close();
		}
	}

	@Test
	public void testHtmlExportForWriter() throws IOException {
		LibreOfficeClient client = LibreOfficeClient.builder().build();
		Assumptions.assumeTrue(client.isAvailable(), "本机未安装 LibreOffice，跳过集成测试");
		try {
			byte[] html = client.convert(minimalDocx("html body"), "html.docx", LibreOfficeExportFormat.HTML);
			String text = new String(html, StandardCharsets.UTF_8);
			assertTrue(text.contains("<html"));
			assertTrue(text.contains("<body"));
			// 导出时文本可能被换行拆开，压缩空白后再比对
			assertTrue(text.replaceAll("\\s+", " ").contains("html body"));
		} finally {
			client.close();
		}
	}

	@Test
	public void testHtmlExportRejectedForImpress() throws IOException {
		LibreOfficeClient client = LibreOfficeClient.builder().executable(MISSING_EXECUTABLE).build();
		try {
			IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
					() -> client.convert(minimalDocx("x"), "a.pptx", LibreOfficeExportFormat.HTML,
							new ByteArrayOutputStream()));
			assertTrue(error.getMessage().contains("impress_html_Export"));
		} finally {
			client.close();
		}
	}

	@Test
	public void testQueueCapacityValidation() {
		assertThrows(IllegalArgumentException.class, () -> LibreOfficeClient.builder().queueCapacity(-2));

		LibreOfficeClient client = LibreOfficeClient.builder().build();
		assertEquals(-1, client.getQueueCapacity());
		assertEquals(0, client.getPendingConversions());

		LibreOfficeClient zeroQueue = LibreOfficeClient.builder().queueCapacity(0).build();
		assertEquals(0, zeroQueue.getQueueCapacity());
	}

	@Test
	public void testQueueFullRejected() throws Exception {
		LibreOfficeClient client = LibreOfficeClient.builder()
				.maxConcurrency(1)
				.queueCapacity(0)
				.build();
		Assumptions.assumeTrue(client.isAvailable(), "本机未安装 LibreOffice，跳过集成测试");

		ExecutorService pool = Executors.newFixedThreadPool(4);
		CountDownLatch start = new CountDownLatch(1);
		try {
			List<Future<String>> futures = new ArrayList<>();
			for (int i = 0; i < 4; i++) {
				futures.add(pool.submit(() -> {
					start.await();
					try {
						client.convertToPdf(minimalDocx("queue"), "queue.docx");
						return "ok";
					} catch (LibreOfficeQueueFullException e) {
						return "rejected";
					}
				}));
			}
			start.countDown();

			List<String> results = new ArrayList<>();
			for (Future<String> future : futures) {
				results.add(future.get(2, TimeUnit.MINUTES));
			}
			assertTrue(results.contains("ok"), "应至少有一个任务成功");
			assertTrue(results.contains("rejected"), "queueCapacity=0 时应有任务被拒绝");
			assertEquals(0, client.getPendingConversions(), "任务结束后在途计数应归零");
		} finally {
			pool.shutdownNow();
			client.close();
		}
	}

	@Test
	public void testCrossModuleConversionRejected() throws IOException {
		LibreOfficeClient client = LibreOfficeClient.builder().executable(MISSING_EXECUTABLE).build();
		Path docx = Files.createTempFile("common-utils-module-", ".docx");
		Path xlsx = Files.createTempFile("common-utils-module-", ".xlsx");
		Path pptx = Files.createTempFile("common-utils-module-", ".pptx");
		Path pdf = Files.createTempFile("common-utils-module-", ".pdf");
		Path unknown = Files.createTempFile("common-utils-module-", ".unknown");
		Path target = Files.createTempFile("common-utils-module-target-", ".out");
		try {
			// 表格转 Word：Calc 没有 MS Word 2007 XML 导出过滤器
			IllegalArgumentException xlsxToDocx = assertThrows(IllegalArgumentException.class,
					() -> client.convert(xlsx, LibreOfficeExportFormat.DOCX, target));
			assertTrue(xlsxToDocx.getMessage().contains("Calc"));
			assertTrue(xlsxToDocx.getMessage().contains("XLSX"));

			// PDF 属于 Draw，转不了 Word
			IllegalArgumentException pdfToDocx = assertThrows(IllegalArgumentException.class,
					() -> client.convert(pdf, LibreOfficeExportFormat.DOCX, target));
			assertTrue(pdfToDocx.getMessage().contains("Draw"));
			assertTrue(pdfToDocx.getMessage().contains("OCR"));

			// 演示文稿转表格
			IllegalArgumentException pptxToXlsx = assertThrows(IllegalArgumentException.class,
					() -> client.convert(pptx, LibreOfficeExportFormat.XLSX, target));
			assertTrue(pptxToXlsx.getMessage().contains("Impress"));

			// 文字文档转表格
			IllegalArgumentException docxToXlsx = assertThrows(IllegalArgumentException.class,
					() -> client.convert(docx, LibreOfficeExportFormat.XLSX, target));
			assertTrue(docxToXlsx.getMessage().contains("Writer"));

			// 字符串格式同样拦截
			IllegalArgumentException stringFormat = assertThrows(IllegalArgumentException.class,
					() -> client.convert(xlsx, "docx:MS Word 2007 XML", target));
			assertTrue(stringFormat.getMessage().contains("Calc"));

			// 同模块放行：校验通过后才会因为找不到 soffice 报 LibreOfficeException
			assertThrows(LibreOfficeException.class,
					() -> client.convert(xlsx, LibreOfficeExportFormat.XLSX, target));
			assertThrows(LibreOfficeException.class,
					() -> client.convert(docx, LibreOfficeExportFormat.DOCX, target));
			assertThrows(LibreOfficeException.class,
					() -> client.convert(pdf, LibreOfficeExportFormat.PDF, target));
			// 扩展名识别不出模块时不拦截
			assertThrows(LibreOfficeException.class,
					() -> client.convert(unknown, LibreOfficeExportFormat.DOCX, target));
			// PDF 永远是合法目标
			assertThrows(LibreOfficeException.class,
					() -> client.convertToPdf(pdf, new ByteArrayOutputStream()));
		} finally {
			Files.deleteIfExists(docx);
			Files.deleteIfExists(xlsx);
			Files.deleteIfExists(pptx);
			Files.deleteIfExists(pdf);
			Files.deleteIfExists(unknown);
			Files.deleteIfExists(target);
		}
	}
}
