package com.github.zhangfuxing.office.libreoffice;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link LibreOfficeClient} 缓存相关测试
 *
 * @author 张福兴
 * @date 2026/12/11
 */
public class LibreOfficeClientCacheTest {

	private static final String MISSING_EXECUTABLE = "target/not-exists-soffice";

	private static final long SIXTY_FOUR_MB = 64L * 1024 * 1024;

	@TempDir
	Path temp;

	@Test
	public void testCacheDisabledByDefault() {
		LibreOfficeClient client = LibreOfficeClient.builder().build();
		assertFalse(client.isCacheEnabled());
		assertNull(client.getCacheDirectory());
		assertEquals(0L, client.getCacheHits());
		assertEquals(0, client.clearCache());
		assertEquals(0, client.cleanExpiredCache());
	}

	@Test
	public void testCacheConfigurationValidation() {
		assertThrows(IllegalArgumentException.class, () -> LibreOfficeClient.builder().cacheStrategy(null));
		assertThrows(IllegalArgumentException.class, () -> LibreOfficeClient.builder().cacheHashThreshold(0));
		assertThrows(IllegalArgumentException.class, () -> LibreOfficeClient.builder().cacheTtl(Duration.ZERO));
		assertThrows(IllegalArgumentException.class, () -> LibreOfficeClient.builder().cacheMaxIdle(Duration.ZERO));
		assertThrows(IllegalArgumentException.class,
				() -> LibreOfficeClient.builder().cacheCleanupInterval(Duration.ZERO));
		// 开启清理必须配缓存目录
		assertThrows(IllegalArgumentException.class,
				() -> LibreOfficeClient.builder().cacheCleanupEnabled(true).build());
	}

	@Test
	public void testCacheHitWorksWithoutLibreOffice() throws IOException {
		Path cacheDirectory = temp.resolve("cache");
		Path source = write("report.txt", "hello cache");

		// 先用同样的配置种一条缓存：可执行文件不存在，指纹取路径字符串，与下面客户端一致
		ConversionCache seed = new ConversionCache(cacheDirectory, CacheStrategy.AUTO, SIXTY_FOUR_MB,
				null, null, Paths.get(MISSING_EXECUTABLE));
		Path output = write("seed.pdf", "%PDF-1.4 seeded");
		seed.store(source, "pdf", null, output);

		List<LibreOfficeProgressEvent> events = new ArrayList<>();
		LibreOfficeClient client = LibreOfficeClient.builder()
				.executable(MISSING_EXECUTABLE)
				.cacheDirectory(cacheDirectory)
				.progressListener(events::add)
				.build();
		try {
			assertFalse(client.isAvailable());

			Path target = temp.resolve("hit.pdf");
			client.convertToPdf(source, target);

			assertTrue(Files.exists(target));
			assertEquals(1L, client.getCacheHits());
			assertEquals(1, events.size());
			assertEquals(LibreOfficeProgressEvent.Stage.COMPLETED, events.get(0).getStage());
			assertTrue(events.get(0).isFromCache());
		} finally {
			client.close();
		}
	}

	@Test
	public void testCacheHitRefreshAndBypass() throws IOException {
		LibreOfficeClient client = LibreOfficeClient.builder()
				.cacheDirectory(temp.resolve("cache"))
				.build();
		Assumptions.assumeTrue(client.isAvailable(), "本机未安装 LibreOffice，跳过集成测试");

		List<LibreOfficeProgressEvent> events = new ArrayList<>();
		client = LibreOfficeClient.builder()
				.cacheDirectory(temp.resolve("cache"))
				.progressListener(events::add)
				.build();
		try {
			Path source = write("report.txt", "hello cache");
			Path first = temp.resolve("first.pdf");
			client.convertToPdf(source, first);

			assertEquals(1L, client.getCacheMisses());
			assertEquals(1L, client.getCacheWrites());
			assertTrue(Files.size(first) > 0L);

			// 第二次走缓存：不启进程，只发一条 COMPLETED
			events.clear();
			Path second = temp.resolve("second.pdf");
			client.convertToPdf(source, second);
			assertEquals(1L, client.getCacheHits());
			assertEquals(1L, client.getCacheWrites());
			assertEquals(1, events.size());
			assertTrue(events.get(0).isFromCache());

			// REFRESH 跳过读取，强制重转并覆盖缓存
			events.clear();
			Path third = temp.resolve("third.pdf");
			client.convertToPdf(source, third, CacheMode.REFRESH);
			assertEquals(2L, client.getCacheWrites());
			assertEquals(1L, client.getCacheHits());
			assertFalse(events.get(events.size() - 1).isFromCache());
			assertEquals(LibreOfficeProgressEvent.Stage.COMPLETED, events.get(events.size() - 1).getStage());

			// BYPASS 不读不写
			events.clear();
			client.convertToPdf(source, temp.resolve("fourth.pdf"), CacheMode.BYPASS);
			assertEquals(1L, client.getCacheHits());
			assertEquals(2L, client.getCacheWrites());

			// 内容变了，AUTO 小文件按内容哈希，缓存自然失效
			Files.writeString(source, "changed content", StandardCharsets.UTF_8);
			client.convertToPdf(source, temp.resolve("fifth.pdf"));
			assertEquals(2L, client.getCacheMisses());
			assertEquals(3L, client.getCacheWrites());

			assertNotNull(client.getCacheDirectory());
		} finally {
			client.close();
		}
	}

	@Test
	public void testByteInputNeverCached() throws IOException {
		LibreOfficeClient client = LibreOfficeClient.builder()
				.cacheDirectory(temp.resolve("cache"))
				.build();
		Assumptions.assumeTrue(client.isAvailable(), "本机未安装 LibreOffice，跳过集成测试");
		try {
			byte[] content = "hello bytes".getBytes(StandardCharsets.UTF_8);
			client.convert(content, "a.txt", "pdf");
			client.convert(content, "a.txt", "pdf");

			assertEquals(0L, client.getCacheHits());
			assertEquals(0L, client.getCacheMisses());
			assertEquals(0L, client.getCacheWrites());
		} finally {
			client.close();
		}
	}

	@Test
	public void testClearAndCleanCache() throws IOException {
		LibreOfficeClient client = LibreOfficeClient.builder()
				.cacheDirectory(temp.resolve("cache"))
				.cacheCleanupEnabled(true)
				.cacheMaxIdle(Duration.ofDays(1))
				.cacheCleanupInterval(Duration.ofHours(1))
				.build();
		Assumptions.assumeTrue(client.isAvailable(), "本机未安装 LibreOffice，跳过集成测试");
		try {
			Path source = write("report.txt", "hello cache");
			client.convertToPdf(source, temp.resolve("out.pdf"));
			assertEquals(1L, client.getCacheWrites());

			// 刚写入的条目不算空闲
			assertEquals(0, client.cleanExpiredCache());
			assertEquals(1, client.clearCache());

			client.convertToPdf(source, temp.resolve("out2.pdf"));
			assertEquals(2L, client.getCacheWrites());
		} finally {
			client.close();
		}
	}

	private Path write(String name, String content) throws IOException {
		Path file = temp.resolve(name);
		Files.createDirectories(file.getParent());
		Files.writeString(file, content, StandardCharsets.UTF_8);
		return file;
	}
}
