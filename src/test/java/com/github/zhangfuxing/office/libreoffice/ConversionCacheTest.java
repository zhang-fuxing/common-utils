package com.github.zhangfuxing.office.libreoffice;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * {@link ConversionCache} 单元测试，不依赖 LibreOffice
 *
 * @author 张福兴
 * @date 2026/12/11
 */
public class ConversionCacheTest {

	@TempDir
	Path temp;

	@Test
	public void testKeyDiffersByFormatAndInputFilter() throws IOException {
		ConversionCache cache = cache(CacheStrategy.CONTENT, 0, null, null);
		Path source = source("report.txt", "hello");

		String pdf = cache.key(source, "pdf", null);
		assertEquals(pdf, cache.key(source, "pdf", null));
		assertNotEquals(pdf, cache.key(source, "docx", null));
		assertNotEquals(pdf, cache.key(source, "pdf", "Text - txt - csv (StarCalc):44,34,76,1"));
	}

	@Test
	public void testContentStrategyIgnoresPath() throws IOException {
		ConversionCache cache = cache(CacheStrategy.CONTENT, 0, null, null);
		Path source = source("report.txt", "same content");
		Path copy = temp.resolve("copy.txt");
		Files.copy(source, copy, StandardCopyOption.REPLACE_EXISTING);

		assertEquals(cache.key(source, "pdf", null), cache.key(copy, "pdf", null));
	}

	@Test
	public void testPathStrategyChangesWithPath() throws IOException {
		ConversionCache cache = cache(CacheStrategy.PATH, 0, null, null);
		Path source = source("report.txt", "same content");
		Path copy = temp.resolve("copy.txt");
		Files.copy(source, copy, StandardCopyOption.REPLACE_EXISTING);

		assertNotEquals(cache.key(source, "pdf", null), cache.key(copy, "pdf", null));
		assertEquals(cache.key(source, "pdf", null), cache.key(source, "pdf", null));
	}

	@Test
	public void testAutoStrategySwitchesByThreshold() throws IOException {
		Path source = source("report.txt", "0123456789");
		Path copy = temp.resolve("copy.txt");
		Files.copy(source, copy, StandardCopyOption.REPLACE_EXISTING);

		ConversionCache byContent = cache(CacheStrategy.AUTO, 1024, null, null);
		assertEquals(byContent.key(source, "pdf", null), byContent.key(copy, "pdf", null));

		ConversionCache byPath = cache(CacheStrategy.AUTO, 4, null, null);
		assertNotEquals(byPath.key(source, "pdf", null), byPath.key(copy, "pdf", null));
	}

	@Test
	public void testStoreThenLookup() throws IOException {
		ConversionCache cache = cache(CacheStrategy.CONTENT, 0, null, null);
		Path source = source("report.txt", "hello");
		Path output = write("out.pdf", "%PDF-1.4 cached");

		cache.store(source, "pdf", null, output);

		Path hit = cache.lookup(source, "pdf", null);
		assertNotNull(hit);
		assertEquals("%PDF-1.4 cached", Files.readString(hit));
		assertEquals(1L, cache.getHits());
		assertEquals(1L, cache.getWrites());
		assertEquals(0L, cache.getMisses());

		// 不同目标格式不会误命中
		assertNull(cache.lookup(source, "docx", null));
		assertEquals(1L, cache.getMisses());
	}

	@Test
	public void testBrokenEntryCountsAsMiss() throws IOException {
		ConversionCache cache = cache(CacheStrategy.CONTENT, 0, null, null);
		Path source = source("report.txt", "hello");
		Path output = write("out.pdf", "%PDF-1.4 cached");
		cache.store(source, "pdf", null, output);

		Path meta = onlyMetaFile();
		Files.writeString(meta, "garbage without version");

		assertNull(cache.lookup(source, "pdf", null));
		assertEquals(1L, cache.getMisses());
		// 损坏条目已被删除，再查还是未命中
		assertNull(cache.lookup(source, "pdf", null));
	}

	@Test
	public void testTtlExpiresEntry() throws Exception {
		ConversionCache cache = cache(CacheStrategy.CONTENT, 0, Duration.ofMillis(1), null);
		Path source = source("report.txt", "hello");
		Path output = write("out.pdf", "%PDF-1.4 cached");
		cache.store(source, "pdf", null, output);

		Thread.sleep(30L);

		assertNull(cache.lookup(source, "pdf", null));
		assertEquals(1L, cache.getMisses());
	}

	@Test
	public void testIdleCleanup() throws Exception {
		ConversionCache cache = cache(CacheStrategy.CONTENT, 0, null, Duration.ofMillis(150));
		Path source = source("report.txt", "hello");
		Path output = write("out.pdf", "%PDF-1.4 cached");
		cache.store(source, "pdf", null, output);

		assertEquals(0, cache.cleanExpired());
		Thread.sleep(300L);

		assertEquals(1, cache.cleanExpired());
		assertEquals(1L, cache.getEvictions());
		assertNull(cache.lookup(source, "pdf", null));
	}

	@Test
	public void testLookupRefreshesIdleTime() throws Exception {
		ConversionCache cache = cache(CacheStrategy.CONTENT, 0, null, Duration.ofMillis(400));
		Path source = source("report.txt", "hello");
		Path output = write("out.pdf", "%PDF-1.4 cached");
		cache.store(source, "pdf", null, output);

		Thread.sleep(250L);
		assertNotNull(cache.lookup(source, "pdf", null));
		Thread.sleep(250L);

		// 命中时刷新了最后使用时间，还没到空闲超时
		assertEquals(0, cache.cleanExpired());
		assertNotNull(cache.lookup(source, "pdf", null));
	}

	@Test
	public void testClear() throws IOException {
		ConversionCache cache = cache(CacheStrategy.CONTENT, 0, null, null);
		Path source = source("report.txt", "hello");
		cache.store(source, "pdf", null, write("out.pdf", "%PDF-1.4 cached"));

		assertNull(cache.lookup(source, "docx", null));
		assertEquals(1, cache.clear());
		assertNull(cache.lookup(source, "pdf", null));
	}

	@Test
	public void testCleanupDisabledByDefault() {
		ConversionCache cache = cache(CacheStrategy.CONTENT, 0, null, null);
		assertFalse(cache.isCleanupEnabled());
		assertEquals(0, cache.cleanExpired());
	}

	@Test
	public void testFingerprintOfMissingExecutable() {
		assertEquals("none", ConversionCache.fingerprint(null));
		Path missing = temp.resolve("no-such-soffice");
		assertEquals(missing.toAbsolutePath().normalize().toString(), ConversionCache.fingerprint(missing));
	}

	// ------------------------------------------------------------------ 辅助

	private ConversionCache cache(CacheStrategy strategy, long threshold, Duration ttl, Duration maxIdle) {
		return new ConversionCache(temp.resolve("cache"), strategy, threshold, ttl, maxIdle, null);
	}

	private Path source(String name, String content) throws IOException {
		Path file = temp.resolve("src").resolve(name);
		Files.createDirectories(file.getParent());
		Files.writeString(file, content, StandardCharsets.UTF_8);
		return file;
	}

	private Path write(String name, String content) throws IOException {
		Path file = temp.resolve(name);
		Files.writeString(file, content, StandardCharsets.UTF_8);
		return file;
	}

	private Path onlyMetaFile() throws IOException {
		try (var stream = Files.walk(temp.resolve("cache"))) {
			return stream.filter(path -> path.getFileName().toString().equals("entry.properties"))
					.findFirst()
					.orElseThrow(() -> new IllegalStateException("没有找到缓存元数据"));
		}
	}
}
