package com.github.zhangfuxing.office.libreoffice.spring;

import java.time.Duration;

import org.junit.jupiter.api.Test;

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
	public void testPrefix() {
		assertEquals("libreoffice.config", LibreOfficeProperties.PREFIX);
	}
}
