package com.github.zhangfuxing.office.libreoffice;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Locale;
import java.util.Properties;
import java.util.concurrent.atomic.LongAdder;

/**
 * 转换结果缓存
 * <p>
 * 目录结构 {@code <cacheDir>/v1/<key 前两位>/<key>/}，条目里两个文件：
 * {@code output.<扩展名>} 和 {@code entry.properties}。元数据最后写入，作为“提交标记”，
 * 读取时元数据缺失或损坏一律按未命中处理，不会拿到半个文件。
 * <p>
 * 同 key 并发由客户端加锁保证；跨进程靠原子 move，最坏情况是重复转换一次。
 *
 * @author 张福兴
 * @version 1.0
 * @date 2026/12/11
 * @email zhangfuxing1010@163.com
 */
final class ConversionCache {

	/**
	 * 缓存布局版本，将来改结构时递增，旧条目自动失效
	 */
	static final String CACHE_VERSION = "1";

	private static final String ROOT = "v1";

	private static final String META = "entry.properties";

	private static final int BUFFER_SIZE = 64 * 1024;

	private final Path root;

	private final CacheStrategy strategy;

	private final long hashThreshold;

	/**
	 * 硬过期时间（从写入算起），null 表示不过期
	 */
	private final Duration ttl;

	/**
	 * 空闲清理时间（从最后一次命中算起），null 表示不清理
	 */
	private final Duration maxIdle;

	private final String engineFingerprint;

	private final LongAdder hits = new LongAdder();

	private final LongAdder misses = new LongAdder();

	private final LongAdder writes = new LongAdder();

	private final LongAdder evictions = new LongAdder();

	private final LongAdder failures = new LongAdder();

	ConversionCache(Path cacheDirectory, CacheStrategy strategy, long hashThreshold,
			Duration ttl, Duration maxIdle, Path executable) {
		this.root = cacheDirectory.toAbsolutePath().normalize().resolve(ROOT);
		this.strategy = strategy;
		this.hashThreshold = hashThreshold;
		this.ttl = ttl;
		this.maxIdle = maxIdle;
		this.engineFingerprint = fingerprint(executable);
	}

	/**
	 * 查找缓存
	 *
	 * @param source      源文件
	 * @param format      目标格式（含过滤器）
	 * @param inputFilter 导入过滤器参数，影响解析结果所以进 key
	 *
	 * @return 命中的产物文件，未命中返回 null
	 */
	Path lookup(Path source, String format, String inputFilter) {
		try {
			return lookup(key(source, format, inputFilter), format);
		} catch (IOException | RuntimeException e) {
			failures.increment();
			return null;
		}
	}

	/**
	 * 按已算好的 key 查找缓存
	 * <p>
	 * 转换流程里 key 只算一次，未命中后回填直接复用，避免大文件重复哈希。
	 *
	 * @param key    缓存键
	 * @param format 目标格式（含过滤器）
	 *
	 * @return 命中的产物文件，未命中返回 null
	 */
	Path lookup(String key, String format) {
		try {
			Path entry = entry(key);
			Path meta = entry.resolve(META);
			Path output = entry.resolve(outputName(format));
			if (!Files.isRegularFile(meta) || !Files.isRegularFile(output) || Files.size(output) <= 0L) {
				misses.increment();
				return null;
			}

			Properties properties = load(meta);
			if (!CACHE_VERSION.equals(properties.getProperty("cacheVersion"))) {
				deleteEntry(entry);
				misses.increment();
				return null;
			}
			if (expired(properties)) {
				deleteEntry(entry);
				misses.increment();
				return null;
			}

			// 命中时刷新元数据时间，作为空闲清理的“最后使用时间”
			Files.setLastModifiedTime(meta, FileTime.fromMillis(System.currentTimeMillis()));
			hits.increment();
			return output;
		} catch (IOException | RuntimeException e) {
			failures.increment();
			return null;
		}
	}

	/**
	 * 写入缓存，失败只计数，不影响转换结果
	 *
	 * @param source      源文件
	 * @param format      目标格式（含过滤器）
	 * @param inputFilter 导入过滤器参数
	 * @param output      转换产物
	 */
	void store(Path source, String format, String inputFilter, Path output) {
		try {
			store(key(source, format, inputFilter), source, format, inputFilter, output);
		} catch (IOException | RuntimeException e) {
			failures.increment();
		}
	}

	/**
	 * 按已算好的 key 写入缓存
	 *
	 * @param key         缓存键
	 * @param source      源文件，仅用于记录元数据
	 * @param format      目标格式（含过滤器）
	 * @param inputFilter 导入过滤器参数
	 * @param output      转换产物
	 */
	void store(String key, Path source, String format, String inputFilter, Path output) {
		try {
			Path entry = entry(key);
			Files.createDirectories(entry);

			Path target = entry.resolve(outputName(format));
			Path temp = Files.createTempFile(entry, "output-", ".tmp");
			try {
				Files.copy(output, temp, StandardCopyOption.REPLACE_EXISTING);
				move(temp, target);
			} finally {
				Files.deleteIfExists(temp);
			}

			Properties properties = new Properties();
			properties.setProperty("cacheVersion", CACHE_VERSION);
			properties.setProperty("strategy", strategy.name());
			properties.setProperty("format", format);
			properties.setProperty("inputFilter", inputFilter == null ? "" : inputFilter);
			properties.setProperty("sourceName", String.valueOf(source.getFileName()));
			properties.setProperty("sourceSize", String.valueOf(sizeQuietly(source)));
			properties.setProperty("engineFingerprint", engineFingerprint);
			properties.setProperty("createdAt", String.valueOf(System.currentTimeMillis()));

			Path metaTemp = Files.createTempFile(entry, "entry-", ".tmp");
			try {
				try (OutputStream out = Files.newOutputStream(metaTemp)) {
					properties.store(out, null);
				}
				move(metaTemp, entry.resolve(META));
			} finally {
				Files.deleteIfExists(metaTemp);
			}
			writes.increment();
		} catch (IOException | RuntimeException e) {
			failures.increment();
		}
	}

	/**
	 * 清理空闲超时的条目
	 *
	 * @return 删除的条目数
	 */
	int cleanExpired() {
		if (maxIdle == null) {
			return 0;
		}
		long deadline = System.currentTimeMillis() - maxIdle.toMillis();
		int removed = 0;
		try (DirectoryStream<Path> shards = Files.newDirectoryStream(root)) {
			for (Path shard : shards) {
				if (!Files.isDirectory(shard)) {
					continue;
				}
				try (DirectoryStream<Path> entries = Files.newDirectoryStream(shard)) {
					for (Path entry : entries) {
						if (!Files.isDirectory(entry)) {
							continue;
						}
						Path meta = entry.resolve(META);
						long lastUsed = Files.isRegularFile(meta)
								? Files.getLastModifiedTime(meta).toMillis()
								: Files.getLastModifiedTime(entry).toMillis();
						if (lastUsed >= deadline) {
							continue;
						}
						LibreOfficeClient.deleteQuietly(entry);
						evictions.increment();
						removed++;
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			failures.increment();
		}
		return removed;
	}

	/**
	 * 清空所有缓存
	 *
	 * @return 删除的条目数
	 */
	int clear() {
		int removed = 0;
		try (DirectoryStream<Path> shards = Files.newDirectoryStream(root)) {
			for (Path shard : shards) {
				if (!Files.isDirectory(shard)) {
					continue;
				}
				try (DirectoryStream<Path> entries = Files.newDirectoryStream(shard)) {
					for (Path entry : entries) {
						if (Files.isDirectory(entry)) {
							removed++;
						}
					}
				}
			}
		} catch (IOException | RuntimeException ignored) {
			// 目录不存在时直接返回 0
		}
		LibreOfficeClient.deleteQuietly(root);
		return removed;
	}

	long getHits() {
		return hits.sum();
	}

	long getMisses() {
		return misses.sum();
	}

	long getWrites() {
		return writes.sum();
	}

	long getEvictions() {
		return evictions.sum();
	}

	long getFailures() {
		return failures.sum();
	}

	boolean isCleanupEnabled() {
		return maxIdle != null;
	}

	Path getRoot() {
		return root;
	}

	// ------------------------------------------------------------------ 内部

	private Path entry(String key) {
		return root.resolve(key.substring(0, 2)).resolve(key);
	}

	private static String outputName(String format) {
		int colon = format.indexOf(':');
		String extension = colon < 0 ? format : format.substring(0, colon);
		return "output." + extension.toLowerCase(Locale.ROOT);
	}

	private boolean expired(Properties properties) {
		if (ttl == null) {
			return false;
		}
		try {
			long createdAt = Long.parseLong(properties.getProperty("createdAt", "0"));
			return System.currentTimeMillis() - createdAt > ttl.toMillis();
		} catch (NumberFormatException e) {
			return true;
		}
	}

	/**
	 * 计算缓存键：源身份 + 扩展名 + 目标格式 + 导入过滤器 + 引擎指纹 + 布局版本
	 */
	String key(Path source, String format, String inputFilter) throws IOException {
		String identity = identity(source);
		String sourceName = String.valueOf(source.getFileName());
		int dot = sourceName.lastIndexOf('.');
		String extension = dot < 0 ? "" : sourceName.substring(dot + 1).toLowerCase(Locale.ROOT);
		String raw = CACHE_VERSION + "\n" + identity + "\n" + extension + "\n" + format
				+ "\n" + (inputFilter == null ? "" : inputFilter) + "\n" + engineFingerprint;
		return sha256(raw.getBytes(java.nio.charset.StandardCharsets.UTF_8));
	}

	private String identity(Path source) throws IOException {
		Path absolute = source.toAbsolutePath().normalize();
		boolean byContent = strategy == CacheStrategy.CONTENT
				|| (strategy == CacheStrategy.AUTO && Files.size(absolute) <= hashThreshold);
		if (byContent) {
			return "content:" + sha256(absolute);
		}
		return "path:" + absolute + "|" + Files.size(absolute) + "|" + Files.getLastModifiedTime(absolute).toMillis();
	}

	private static String sha256(Path file) throws IOException {
		MessageDigest digest = newDigest();
		try (InputStream in = Files.newInputStream(file)) {
			byte[] buffer = new byte[BUFFER_SIZE];
			int read;
			while ((read = in.read(buffer)) >= 0) {
				digest.update(buffer, 0, read);
			}
		}
		return hex(digest.digest());
	}

	private static String sha256(byte[] content) {
		return hex(newDigest().digest(content));
	}

	private static MessageDigest newDigest() {
		try {
			return MessageDigest.getInstance("SHA-256");
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("当前 JVM 不支持 SHA-256", e);
		}
	}

	private static String hex(byte[] bytes) {
		StringBuilder text = new StringBuilder(bytes.length * 2);
		for (byte b : bytes) {
			text.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
		}
		return text.toString();
	}

	private static Properties load(Path meta) throws IOException {
		Properties properties = new Properties();
		try (InputStream in = Files.newInputStream(meta)) {
			properties.load(in);
		}
		return properties;
	}

	/**
	 * 缓存目录可能和临时目录不在同一个卷，原子 move 失败时退化为普通替换
	 */
	private static void move(Path source, Path target) throws IOException {
		try {
			Files.move(source, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	private static long sizeQuietly(Path file) {
		try {
			return Files.size(file);
		} catch (IOException e) {
			return -1L;
		}
	}

	/**
	 * 删除损坏或过期的条目，失败不抛出
	 */
	private static void deleteEntry(Path entry) {
		LibreOfficeClient.deleteQuietly(entry);
	}

	/**
	 * 可执行文件指纹：路径 + 大小 + 修改时间，升级 LibreOffice 后旧缓存自动失效
	 */
	static String fingerprint(Path executable) {
		if (executable == null) {
			return "none";
		}
		try {
			Path absolute = executable.toAbsolutePath().normalize();
			return absolute + "|" + Files.size(absolute) + "|" + Files.getLastModifiedTime(absolute).toMillis();
		} catch (IOException | RuntimeException e) {
			return executable.toAbsolutePath().normalize().toString();
		}
	}
}
