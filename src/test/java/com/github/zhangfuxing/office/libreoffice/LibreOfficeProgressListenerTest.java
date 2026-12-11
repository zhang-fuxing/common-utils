package com.github.zhangfuxing.office.libreoffice;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link LibreOfficeProgressEvent} 与 {@link LibreOfficeProgressListener} 单元测试
 *
 * @author 张福兴
 * @date 2026/12/11
 */
public class LibreOfficeProgressListenerTest {

	@Test
	public void testEventDescribe() {
		LibreOfficeProgressEvent converting = new LibreOfficeProgressEvent(
				LibreOfficeProgressEvent.Stage.CONVERTING, "report.docx", "pdf", 2048,
				Duration.ofMillis(1200), Duration.ofMinutes(2), null, false);

		String text = converting.describe();
		assertTrue(text.contains("转换中"));
		assertTrue(text.contains("report.docx"));
		assertTrue(text.contains("1200"));
		assertTrue(text.contains("2048"));
		assertTrue(text.contains("120 s"));
		assertNull(converting.getError());
		assertFalse(converting.isTerminal());

		LibreOfficeProgressEvent completed = new LibreOfficeProgressEvent(
				LibreOfficeProgressEvent.Stage.COMPLETED, "report.docx", "pdf", 2048,
				Duration.ofSeconds(2), Duration.ofMinutes(2), null, false);
		assertTrue(completed.isTerminal());

		IllegalStateException error = new IllegalStateException("进程被强杀");
		LibreOfficeProgressEvent failed = new LibreOfficeProgressEvent(
				LibreOfficeProgressEvent.Stage.FAILED, "report.docx", "pdf", -1,
				Duration.ofSeconds(3), Duration.ofMinutes(2), error, false);
		assertTrue(failed.isTerminal());
		assertSame(error, failed.getError());
		assertTrue(failed.describe().contains("进程被强杀"));
		assertFalse(failed.isFromCache());

		LibreOfficeProgressEvent cached = new LibreOfficeProgressEvent(
				LibreOfficeProgressEvent.Stage.COMPLETED, "report.docx", "pdf", 2048,
				Duration.ofMillis(15), Duration.ofMinutes(2), null, true);
		assertTrue(cached.isFromCache());
		assertTrue(cached.describe().contains("命中缓存"));
		assertFalse(completed.describe().contains("命中缓存"));
	}

	@Test
	public void testConsoleListener() {
		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		PrintStream out = new PrintStream(buffer, true, StandardCharsets.UTF_8);
		LibreOfficeProgressListener listener = LibreOfficeProgressListener.console(out);

		listener.onProgress(new LibreOfficeProgressEvent(LibreOfficeProgressEvent.Stage.QUEUED,
				"a.docx", "pdf", -1, Duration.ZERO, Duration.ofMinutes(2), null, false));
		listener.onProgress(new LibreOfficeProgressEvent(LibreOfficeProgressEvent.Stage.CONVERTING,
				"a.docx", "pdf", 1024, Duration.ofMillis(1100), Duration.ofMinutes(2), null, false));
		listener.onProgress(new LibreOfficeProgressEvent(LibreOfficeProgressEvent.Stage.COMPLETED,
				"a.docx", "pdf", 1024, Duration.ofMillis(2300), Duration.ofMinutes(2), null, false));

		String text = buffer.toString(StandardCharsets.UTF_8);
		assertTrue(text.contains("已受理"));
		assertTrue(text.contains("转换中"));
		assertTrue(text.contains("转换完成"));
		assertTrue(text.contains("a.docx"));
		// 心跳用回车覆盖，完成时收尾换行
		assertTrue(text.contains("\r"));
		assertEquals('\n', text.charAt(text.length() - 1));
	}
}
