package com.github.zhangfuxing.office.libreoffice.spring;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import com.github.zhangfuxing.office.libreoffice.LibreOfficeClient;
import com.github.zhangfuxing.office.libreoffice.MergeableLibreOfficeClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link LibreOfficeAutoConfiguration} 单元测试
 *
 * @author 张福兴
 * @date 2026/12/10
 */
public class LibreOfficeAutoConfigurationTest {

	private static final String AUTO_CONFIGURATION_IMPORTS =
			"META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports";

	@Test
	public void testAutoConfigurationRegistered() throws IOException {
		String imports = readResource(AUTO_CONFIGURATION_IMPORTS);
		assertTrue(imports.contains(LibreOfficeAutoConfiguration.class.getName()),
				"自动配置未注册到 " + AUTO_CONFIGURATION_IMPORTS);
	}

	@Test
	public void testBeanPropertiesMapped() throws IOException {
		Path tempDirectory = Files.createTempDirectory("common-utils-libreoffice-test-");
		try {
			LibreOfficeProperties properties = new LibreOfficeProperties();
			properties.setExecutable("target/not-exists-soffice");
			properties.setTimeout(Duration.ofSeconds(45));
			properties.setMaxConcurrency(3);
			properties.setQueueCapacity(5);
			properties.setTempDirectory(tempDirectory.toString());

			LibreOfficeClient client = new LibreOfficeAutoConfiguration().libreOfficeClient(properties);
			try {
				assertEquals(3, client.getMaxConcurrency());
				assertEquals(5, client.getQueueCapacity());
				assertEquals(Duration.ofSeconds(45), client.getTimeout());
				assertFalse(client.isAvailable());
			} finally {
				client.close();
			}
		} finally {
			Files.deleteIfExists(tempDirectory);
		}
	}

	@Test
	public void testBeanUsesDefaults() {
		LibreOfficeProperties properties = new LibreOfficeProperties();
		properties.setExecutable("target/not-exists-soffice");

		LibreOfficeClient client = new LibreOfficeAutoConfiguration().libreOfficeClient(properties);
		try {
			assertEquals(1, client.getMaxConcurrency());
			assertEquals(Duration.ofMinutes(2), client.getTimeout());
			assertEquals(-1, client.getQueueCapacity());
		} finally {
			client.close();
		}
	}

	@Test
	public void testContextProvidesClient() {
		try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
			context.register(LibreOfficeAutoConfiguration.class);
			context.refresh();
			assertNotNull(context.getBean(LibreOfficeClient.class));
			assertNotNull(context.getBean(LibreOfficeProperties.class));
		}
	}

	@Test
	public void testMergeBeanAbsentByDefault() {
		try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
			context.register(LibreOfficeAutoConfiguration.class);
			context.refresh();
			assertTrue(context.getBeansOfType(MergeableLibreOfficeClient.class).isEmpty());
		}
	}

	@Test
	public void testMergeBeanEnabledByProperty() {
		System.setProperty(LibreOfficeProperties.PREFIX + ".merge-enabled", "true");
		try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
			context.register(LibreOfficeAutoConfiguration.class);
			context.refresh();
			MergeableLibreOfficeClient mergeable = context.getBean(MergeableLibreOfficeClient.class);
			assertNotNull(mergeable);
			assertEquals(context.getBean(LibreOfficeClient.class), mergeable.getDelegate());
		} finally {
			System.clearProperty(LibreOfficeProperties.PREFIX + ".merge-enabled");
		}
	}

	@Test
	public void testDisabledByProperty() {
		System.setProperty(LibreOfficeProperties.PREFIX + ".enabled", "false");
		try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
			context.register(LibreOfficeAutoConfiguration.class);
			context.refresh();
			assertTrue(context.getBeansOfType(LibreOfficeClient.class).isEmpty());
		} finally {
			System.clearProperty(LibreOfficeProperties.PREFIX + ".enabled");
		}
	}

	private static String readResource(String path) throws IOException {
		try (InputStream in = LibreOfficeAutoConfigurationTest.class.getClassLoader().getResourceAsStream(path)) {
			assertNotNull(in, "资源不存在：" + path);
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}
}
