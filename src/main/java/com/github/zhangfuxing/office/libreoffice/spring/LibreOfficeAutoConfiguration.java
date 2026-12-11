package com.github.zhangfuxing.office.libreoffice.spring;

import java.nio.file.InvalidPathException;
import java.nio.file.Paths;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import com.github.zhangfuxing.office.libreoffice.LibreOfficeClient;
import com.github.zhangfuxing.office.libreoffice.MergeableLibreOfficeClient;

/**
 * LibreOffice 自动配置
 * <p>
 * 应用引入 common-utils 后，只要 classpath 中存在 Spring Boot，
 * 容器里就会自动出现一个 {@link LibreOfficeClient} Bean。
 * <p>
 * 未安装 LibreOffice 时不会阻止应用启动，只是 {@code client.isAvailable()} 为 {@code false}，
 * 真正调用转换时才会抛出带安装指引的异常。
 *
 * @author 张福兴
 * @version 1.0
 * @date 2026/12/10
 * @email zhangfuxing1010@163.com
 */
@AutoConfiguration
@ConditionalOnProperty(prefix = LibreOfficeProperties.PREFIX, name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(LibreOfficeProperties.class)
public class LibreOfficeAutoConfiguration {

	/**
	 * 注册 LibreOffice 客户端
	 *
	 * @param properties 配置项
	 *
	 * @return LibreOffice 客户端
	 */
	@Bean(destroyMethod = "close")
	@ConditionalOnMissingBean
	public LibreOfficeClient libreOfficeClient(LibreOfficeProperties properties) {
		LibreOfficeClient.Builder builder = LibreOfficeClient.builder();

		if (properties.getExecutable() != null && !properties.getExecutable().isBlank()) {
			builder.executable(properties.getExecutable().trim());
		}
		if (properties.getTimeout() != null) {
			builder.timeout(properties.getTimeout());
		}
		if (properties.getMaxConcurrency() > 0) {
			builder.maxConcurrency(properties.getMaxConcurrency());
		}
		// -1 是不限制，0 是不排队，其余值就是等待队列长度
		builder.queueCapacity(properties.getQueueCapacity());
		if (properties.getTempDirectory() != null && !properties.getTempDirectory().isBlank()) {
			try {
				builder.tempDirectory(Paths.get(properties.getTempDirectory().trim()));
			} catch (InvalidPathException e) {
				throw new IllegalStateException("libreoffice.config.temp-directory 配置非法："
						+ properties.getTempDirectory(), e);
			}
		}
		boolean cacheConfigured = properties.getCacheDirectory() != null && !properties.getCacheDirectory().isBlank();
		if (properties.isCacheCleanupEnabled() && !cacheConfigured) {
			throw new IllegalStateException(
					"libreoffice.config.cache-cleanup-enabled=true 时必须同时配置 cache-directory");
		}
		if (cacheConfigured) {
			try {
				builder.cacheDirectory(Paths.get(properties.getCacheDirectory().trim()));
			} catch (InvalidPathException e) {
				throw new IllegalStateException("libreoffice.config.cache-directory 配置非法："
						+ properties.getCacheDirectory(), e);
			}
			builder.cacheStrategy(properties.getCacheStrategy());
			if (properties.getCacheHashThreshold() != null) {
				builder.cacheHashThreshold(properties.getCacheHashThreshold().toBytes());
			}
			builder.cacheTtl(properties.getCacheTtl());
			builder.cacheCleanupEnabled(properties.isCacheCleanupEnabled());
			if (properties.getCacheMaxIdle() != null) {
				builder.cacheMaxIdle(properties.getCacheMaxIdle());
			}
			if (properties.getCacheCleanupInterval() != null) {
				builder.cacheCleanupInterval(properties.getCacheCleanupInterval());
			}
		}
		return builder.build();
	}

	/**
	 * 注册支持文档合并的客户端
	 * <p>
	 * 需要显式开启 {@code libreoffice.config.merge-enabled=true}，
	 * 且 classpath 中要有 PDFBox（{@code org.apache.pdfbox:pdfbox}）。
	 * 它只是包在 {@link LibreOfficeClient} 外面的一层装饰器，自身不持有进程池，
	 * 因此关闭动作交给核心 Bean，这里 {@code destroyMethod} 置空避免重复关闭。
	 *
	 * @param client 核心客户端
	 *
	 * @return 支持合并的客户端
	 */
	@Bean(destroyMethod = "")
	@ConditionalOnMissingBean
	@ConditionalOnProperty(prefix = LibreOfficeProperties.PREFIX, name = "merge-enabled", havingValue = "true")
	@ConditionalOnClass(name = "org.apache.pdfbox.pdmodel.PDDocument")
	public MergeableLibreOfficeClient mergeableLibreOfficeClient(LibreOfficeClient client) {
		return new MergeableLibreOfficeClient(client);
	}
}
