package com.github.zhangfuxing.office.libreoffice.spring;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

import com.github.zhangfuxing.office.libreoffice.CacheStrategy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link LibreOfficeProperties} 单元测试
 *
 * @author 张福兴
 * @date 2026/12/10
 */
public class LibreOfficePropertiesTest {

	@Test
	public void testDefaults() {
		LibreOfficeProperties properties = new LibreOfficeProperties();

		assertTrue(properties.isEnabled());
		assertNull(properties.getExecutable());
		assertEquals(Duration.ofMinutes(2), properties.getTimeout());
		assertEquals(1, properties.getMaxConcurrency());
		assertNull(properties.getTempDirectory());
		assertFalse(properties.isMergeEnabled());
		assertEquals(-1, properties.getQueueCapacity());
	}

	@Test
	public void testQueueCapacity() {
		LibreOfficeProperties properties = new LibreOfficeProperties();
		properties.setQueueCapacity(3);
		assertEquals(3, properties.getQueueCapacity());
	}

	@Test
	public void testMergeEnabled() {
		LibreOfficeProperties properties = new LibreOfficeProperties();
		properties.setMergeEnabled(true);
		assertTrue(properties.isMergeEnabled());
	}

	@Test
	public void testCacheDefaults() {
		LibreOfficeProperties properties = new LibreOfficeProperties();

		assertNull(properties.getCacheDirectory());
		assertEquals(CacheStrategy.AUTO, properties.getCacheStrategy());
		assertEquals(DataSize.ofMegabytes(64), properties.getCacheHashThreshold());
		assertNull(properties.getCacheTtl());
		assertFalse(properties.isCacheCleanupEnabled());
		assertEquals(Duration.ofDays(30), properties.getCacheMaxIdle());
		assertEquals(Duration.ofHours(1), properties.getCacheCleanupInterval());
	}

	@Test
	public void testCacheSetters() {
		LibreOfficeProperties properties = new LibreOfficeProperties();
		properties.setCacheDirectory("H:/cache");
		properties.setCacheStrategy(CacheStrategy.PATH);
		properties.setCacheHashThreshold(DataSize.ofMegabytes(8));
		properties.setCacheTtl(Duration.ofDays(7));
		properties.setCacheCleanupEnabled(true);
		properties.setCacheMaxIdle(Duration.ofDays(3));
		properties.setCacheCleanupInterval(Duration.ofMinutes(15));

		assertEquals("H:/cache", properties.getCacheDirectory());
		assertEquals(CacheStrategy.PATH, properties.getCacheStrategy());
		assertEquals(8L * 1024 * 1024, properties.getCacheHashThreshold().toBytes());
		assertEquals(Duration.ofDays(7), properties.getCacheTtl());
		assertTrue(properties.isCacheCleanupEnabled());
		assertEquals(Duration.ofDays(3), properties.getCacheMaxIdle());
		assertEquals(Duration.ofMinutes(15), properties.getCacheCleanupInterval());
	}

	@Test
	public void testPrefix() {
		assertEquals("libreoffice.config", LibreOfficeProperties.PREFIX);
	}
}
