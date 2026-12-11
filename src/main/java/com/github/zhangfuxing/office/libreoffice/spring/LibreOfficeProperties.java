package com.github.zhangfuxing.office.libreoffice.spring;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

import com.github.zhangfuxing.office.libreoffice.CacheStrategy;

import java.time.Duration;

/**
 * LibreOffice 配置项
 * <p>
 * 配置前缀：{@code libreoffice.config}
 *
 * @author 张福兴
 * @version 1.0
 * @date 2026/12/10
 * @email zhangfuxing1010@163.com
 */
@ConfigurationProperties(prefix = LibreOfficeProperties.PREFIX)
public class LibreOfficeProperties {

	public static final String PREFIX = "libreoffice.config";

	/**
	 * 是否启用自动配置
	 */
	private boolean enabled = true;

	/**
	 * soffice 可执行文件路径，为空时自动查找
	 */
	private String executable;

	/**
	 * 单次转换超时时间
	 */
	private Duration timeout = Duration.ofMinutes(2);

	/**
	 * 同时运行的最大转换进程数
	 */
	private int maxConcurrency = 1;

	/**
	 * 等待队列上限，-1 表示不限制，0 表示不允许排队
	 */
	private int queueCapacity = -1;

	/**
	 * 临时文件根目录，为空时使用系统临时目录
	 */
	private String tempDirectory;

	/**
	 * 是否注册支持文档合并的客户端，需要 classpath 中存在 PDFBox
	 */
	private boolean mergeEnabled = false;

	/**
	 * 转换结果缓存目录，为空表示不启用缓存
	 */
	private String cacheDirectory;

	/**
	 * 源文件身份计算方式
	 */
	private CacheStrategy cacheStrategy = CacheStrategy.AUTO;

	/**
	 * AUTO 策略下按内容哈希的最大文件大小，超过改用路径
	 */
	private DataSize cacheHashThreshold = DataSize.ofMegabytes(64);

	/**
	 * 缓存有效期，为空表示不过期
	 */
	private Duration cacheTtl;

	/**
	 * 是否开启空闲缓存自动清理
	 */
	private boolean cacheCleanupEnabled = false;

	/**
	 * 空闲多久算过期
	 */
	private Duration cacheMaxIdle = Duration.ofDays(30);

	/**
	 * 清理扫描周期
	 */
	private Duration cacheCleanupInterval = Duration.ofHours(1);

	public boolean isEnabled() {
		return enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public String getExecutable() {
		return executable;
	}

	public void setExecutable(String executable) {
		this.executable = executable;
	}

	public Duration getTimeout() {
		return timeout;
	}

	public void setTimeout(Duration timeout) {
		this.timeout = timeout;
	}

	public int getMaxConcurrency() {
		return maxConcurrency;
	}

	public void setMaxConcurrency(int maxConcurrency) {
		this.maxConcurrency = maxConcurrency;
	}

	public int getQueueCapacity() {
		return queueCapacity;
	}

	public void setQueueCapacity(int queueCapacity) {
		this.queueCapacity = queueCapacity;
	}

	public String getTempDirectory() {
		return tempDirectory;
	}

	public void setTempDirectory(String tempDirectory) {
		this.tempDirectory = tempDirectory;
	}

	public boolean isMergeEnabled() {
		return mergeEnabled;
	}

	public void setMergeEnabled(boolean mergeEnabled) {
		this.mergeEnabled = mergeEnabled;
	}

	public String getCacheDirectory() {
		return cacheDirectory;
	}

	public void setCacheDirectory(String cacheDirectory) {
		this.cacheDirectory = cacheDirectory;
	}

	public CacheStrategy getCacheStrategy() {
		return cacheStrategy;
	}

	public void setCacheStrategy(CacheStrategy cacheStrategy) {
		this.cacheStrategy = cacheStrategy;
	}

	public DataSize getCacheHashThreshold() {
		return cacheHashThreshold;
	}

	public void setCacheHashThreshold(DataSize cacheHashThreshold) {
		this.cacheHashThreshold = cacheHashThreshold;
	}

	public Duration getCacheTtl() {
		return cacheTtl;
	}

	public void setCacheTtl(Duration cacheTtl) {
		this.cacheTtl = cacheTtl;
	}

	public boolean isCacheCleanupEnabled() {
		return cacheCleanupEnabled;
	}

	public void setCacheCleanupEnabled(boolean cacheCleanupEnabled) {
		this.cacheCleanupEnabled = cacheCleanupEnabled;
	}

	public Duration getCacheMaxIdle() {
		return cacheMaxIdle;
	}

	public void setCacheMaxIdle(Duration cacheMaxIdle) {
		this.cacheMaxIdle = cacheMaxIdle;
	}

	public Duration getCacheCleanupInterval() {
		return cacheCleanupInterval;
	}

	public void setCacheCleanupInterval(Duration cacheCleanupInterval) {
		this.cacheCleanupInterval = cacheCleanupInterval;
	}
}
