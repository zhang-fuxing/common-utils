package com.github.zhangfuxing.office.libreoffice;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * LibreOffice 文档转换客户端，把 Word / Excel / 文本等文档转换为 PDF 或其他格式
 * <p>
 * 实现方式：每次转换启动一个 {@code soffice --headless --convert-to} 进程，通过输出目录取回结果。
 * 不使用 UNO 桥接，原因：
 * <ul>
 *     <li>UNO 打开 Impress（pptx）会阻塞不回包，把调用线程甚至整个服务拖死；CLI 转换稳定</li>
 *     <li>UNO 桥接线程不是守护线程，main 结束后 JVM 不会自动退出，需要 {@code System.exit(0)}</li>
 *     <li>CLI 进程天然隔离，超时可以直接杀掉进程树，不会污染宿主 JVM</li>
 * </ul>
 * <p>
 * 内存占用：除 {@code byte[]} 相关方法外，输入按流复制到临时文件、结果从临时文件流式写出，
 * 堆内存不随文档大小增长，适合几百 MB 的文档。
 * <p>
 * 并发：一个 soffice 进程同一时刻只处理一个转换，因此这里每次转换都启动独立进程，
 * 并分配独立的 {@code -env:UserInstallation} 用户配置目录，避免多个实例争用同一个 profile。
 * {@link #getMaxConcurrency()} 控制同时运行的进程数。
 * <p>
 * 缓存：配置 {@code cacheDirectory} 后，相同的转换任务（同一源文件、同一目标格式、同一导入参数、
 * 同一 LibreOffice 版本）直接复用上次的产物，不再启动进程。传 {@link CacheMode#REFRESH} 可跳过读取、
 * 强制重转并刷新缓存，传 {@link CacheMode#BYPASS} 表示这次既不读也不写。缓存只对 {@code Path} 入参生效。
 * <p>
 * 例：
 * <pre>{@code
 * LibreOfficeClient client = LibreOfficeClient.create();
 *
 * // Word 转 PDF，流式写文件，不占堆内存
 * client.convertToPdf(Paths.get("report.docx"), Paths.get("report.pdf"));
 *
 * // 写到自己准备的输出流
 * try (OutputStream out = response.getOutputStream()) {
 *     client.convertToPdf(Paths.get("report.docx"), out);
 * }
 *
 * client.close();
 * }</pre>
 * <p>
 * 未安装 LibreOffice 时 {@link #isAvailable()} 返回 {@code false}，转换会抛出带安装提示的
 * {@link LibreOfficeException}，不会在创建客户端时直接失败。
 * <p>
 * <b>格式边界</b>：{@code convertToPdf} 任何 LibreOffice 能打开的文档都能用；
 * 而 {@code convert(...)} 换格式时，目标格式必须和源文档属于同一个模块——
 * Writer（doc/docx/odt/rtf/txt）只能互转或转 PDF / HTML，Calc（xls/xlsx/ods/csv）只能互转或转 PDF / HTML，
 * Impress（ppt/pptx/odp）只能互转或转 PDF。xlsx 转 docx、pdf 转 docx 这类跨模块请求
 * 在 LibreOffice 里没有对应的导出过滤器，本库会在启动进程前抛出
 * {@link IllegalArgumentException} 并列出该模块可用的格式，详见 {@link LibreOfficeDocumentType}。
 *
 * @author 张福兴
 * @version 1.0
 * @date 2026/12/10
 * @email zhangfuxing1010@163.com
 */
public class LibreOfficeClient implements LibreOfficeConverter {

	private static final List<String> HEADLESS_ARGS = List.of(
			"--headless",
			"--norestore",
			"--nologo",
			"--nodefault",
			"--nolockcheck",
			"--nofirststartwizard"
	);

	private static final String PDF = "pdf";

	private static final int LOG_LIMIT = 4000;

	/**
	 * 进程退出后等待输出文件落盘的最长时间
	 */
	private static final Duration OUTPUT_GRACE = Duration.ofSeconds(5);

	/**
	 * 转换期间心跳间隔
	 */
	private static final long HEARTBEAT_NANOS = Duration.ofSeconds(1).toNanos();

	/**
	 * 等待进程退出的轮询间隔，决定心跳的精度
	 */
	private static final long POLL_MILLIS = 200L;

	private final Path executable;

	private final Duration timeout;

	private final int maxConcurrency;

	private final Path tempDirectory;

	private final Map<String, String> inputFilters;

	private final LibreOfficeProgressListener progressListener;

	private final int queueCapacity;

	private final ConversionQueue queue;

	/**
	 * 转换结果缓存，未配置缓存目录时为 null
	 */
	private final ConversionCache cache;

	/**
	 * 缓存清理调度线程，守护线程，避免拖住 JVM 退出
	 */
	private final ScheduledExecutorService cacheCleaner;

	private final AtomicBoolean closed = new AtomicBoolean(false);

	private final Object initLock = new Object();

	private volatile Path workRoot;

	private volatile BlockingQueue<Path> profiles;

	protected LibreOfficeClient(Builder builder) {
		this.executable = builder.executable;
		this.timeout = builder.timeout;
		this.maxConcurrency = builder.maxConcurrency;
		this.tempDirectory = builder.tempDirectory;
		this.inputFilters = Collections.unmodifiableMap(new LinkedHashMap<>(builder.inputFilters));
		this.progressListener = builder.progressListener;
		this.queueCapacity = builder.queueCapacity;
		this.queue = new ConversionQueue(builder.maxConcurrency, builder.queueCapacity);
		this.cache = builder.cacheDirectory == null ? null : new ConversionCache(builder.cacheDirectory,
				builder.cacheStrategy, builder.cacheHashThreshold, builder.cacheTtl,
				builder.cacheCleanupEnabled ? builder.cacheMaxIdle : null, builder.executable);
		this.cacheCleaner = startCacheCleaner(builder);
	}

	/**
	 * 启动缓存清理线程，没配缓存或没开启清理时返回 null
	 */
	private ScheduledExecutorService startCacheCleaner(Builder builder) {
		if (cache == null || !cache.isCleanupEnabled()) {
			return null;
		}
		ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
			Thread thread = new Thread(runnable, "libreoffice-cache-cleaner");
			thread.setDaemon(true);
			return thread;
		});
		long interval = builder.cacheCleanupInterval.toMillis();
		scheduler.scheduleWithFixedDelay(cache::cleanExpired, interval, interval, TimeUnit.MILLISECONDS);
		return scheduler;
	}

	/**
	 * 创建客户端，自动查找本机安装的 LibreOffice
	 */
	public static LibreOfficeClient create() {
		return builder().build();
	}

	/**
	 * 创建构建器
	 */
	public static Builder builder() {
		return new Builder();
	}

	/**
	 * LibreOffice 是否可用
	 */
	public boolean isAvailable() {
		return executable != null && Files.isRegularFile(executable);
	}

	/**
	 * 当前使用的 soffice 路径，未找到时为 null
	 */
	public Path getExecutable() {
		return executable;
	}

	/**
	 * 单次转换超时时间
	 */
	public Duration getTimeout() {
		return timeout;
	}

	/**
	 * 同时运行的最大转换进程数
	 */
	public int getMaxConcurrency() {
		return maxConcurrency;
	}

	// -------------------------------------------------------------------- 转 PDF

	/**
	 * 转换为 PDF，返回字节数组
	 * <p>
	 * 结果会完整读入内存，超大文档请改用
	 * {@link #convertToPdf(Path, OutputStream)} 或 {@link #convertToPdf(Path, Path)}。
	 *
	 * @param content  文档内容
	 * @param fileName 文件名，需带扩展名，用于识别输入格式，如 {@code report.docx}
	 *
	 * @return PDF 内容
	 */
	public byte[] convertToPdf(byte[] content, String fileName) {
		return convert(content, fileName, PDF);
	}

	/**
	 * 转换为 PDF 并写入输出流，不关闭输出流
	 *
	 * @param content      文档内容
	 * @param fileName     文件名，需带扩展名
	 * @param outputStream 输出流
	 */
	public void convertToPdf(byte[] content, String fileName, OutputStream outputStream) {
		convert(content, fileName, PDF, outputStream);
	}

	/**
	 * 转换为 PDF 并写入输出流，输入流只读取到末尾，不会被关闭
	 *
	 * @param content      文档内容
	 * @param fileName     文件名，需带扩展名
	 * @param outputStream 输出流
	 */
	public void convertToPdf(InputStream content, String fileName, OutputStream outputStream) {
		convert(content, fileName, PDF, outputStream);
	}

	/**
	 * 文件转换为 PDF 并写入输出流
	 *
	 * @param source       源文件
	 * @param outputStream 输出流
	 */
	public void convertToPdf(File source, OutputStream outputStream) {
		if (source == null) {
			throw new IllegalArgumentException("source 不能为 null");
		}
		convert(source.toPath(), PDF, outputStream);
	}

	/**
	 * 文件转换为 PDF 并写入输出流
	 *
	 * @param source       源文件
	 * @param outputStream 输出流
	 */
	public void convertToPdf(Path source, OutputStream outputStream) {
		convert(source, PDF, outputStream);
	}

	/**
	 * 文件转换为 PDF 并写入输出流，可指定缓存模式
	 *
	 * @param source       源文件
	 * @param outputStream 输出流
	 * @param cacheMode    缓存模式，{@link CacheMode#REFRESH} 强制重转并覆盖缓存
	 */
	public void convertToPdf(Path source, OutputStream outputStream, CacheMode cacheMode) {
		convert(source, PDF, outputStream, cacheMode);
	}

	/**
	 * 文件转换为 PDF 并写入目标文件，自动创建父目录
	 *
	 * @param source 源文件
	 * @param target 目标 PDF 文件
	 */
	public void convertToPdf(File source, File target) {
		if (source == null) {
			throw new IllegalArgumentException("source 不能为 null");
		}
		if (target == null) {
			throw new IllegalArgumentException("target 不能为 null");
		}
		convert(source.toPath(), PDF, target.toPath());
	}

	/**
	 * 文件转换为 PDF 并写入目标文件，自动创建父目录
	 *
	 * @param source 源文件
	 * @param target 目标 PDF 文件
	 */
	public void convertToPdf(Path source, Path target) {
		convert(source, PDF, target);
	}

	/**
	 * 文件转换为 PDF 并写入目标文件，可指定缓存模式
	 *
	 * @param source    源文件
	 * @param target    目标 PDF 文件
	 * @param cacheMode 缓存模式，{@link CacheMode#REFRESH} 强制重转并覆盖缓存
	 */
	public void convertToPdf(Path source, Path target, CacheMode cacheMode) {
		convert(source, PDF, target, cacheMode);
	}

	// -------------------------------------------------------------------- 转其他格式

	/**
	 * 转换为指定格式，返回字节数组
	 * <p>
	 * 结果会完整读入内存，超大文档请改用流式方法。
	 *
	 * @param content      文档内容
	 * @param fileName     文件名，需带扩展名
	 * @param targetFormat 目标格式，如 {@code pdf}、{@code html}，可带过滤器 {@code pdf:writer_pdf_Export}
	 *
	 * @return 转换结果
	 */
	public byte[] convert(byte[] content, String fileName, String targetFormat) {
		if (content == null) {
			throw new IllegalArgumentException("content 不能为 null");
		}
		return execute(fileName, targetFormat, null, CacheMode.BYPASS, input -> Files.write(input, content), Files::readAllBytes);
	}

	/**
	 * 转换为指定格式并写入输出流，不关闭输出流
	 *
	 * @param content      文档内容
	 * @param fileName     文件名，需带扩展名
	 * @param targetFormat 目标格式
	 * @param outputStream 输出流
	 */
	public void convert(byte[] content, String fileName, String targetFormat, OutputStream outputStream) {
		if (content == null) {
			throw new IllegalArgumentException("content 不能为 null");
		}
		if (outputStream == null) {
			throw new IllegalArgumentException("outputStream 不能为 null");
		}
		execute(fileName, targetFormat, null, CacheMode.BYPASS, input -> Files.write(input, content), output -> {
			copyToStream(output, outputStream);
			return null;
		});
	}

	/**
	 * 转换为指定格式并写入输出流，输入流不会被关闭
	 *
	 * @param content      文档内容
	 * @param fileName     文件名，需带扩展名
	 * @param targetFormat 目标格式
	 * @param outputStream 输出流
	 */
	public void convert(InputStream content, String fileName, String targetFormat, OutputStream outputStream) {
		if (content == null) {
			throw new IllegalArgumentException("content 不能为 null");
		}
		if (outputStream == null) {
			throw new IllegalArgumentException("outputStream 不能为 null");
		}
		execute(fileName, targetFormat, null, CacheMode.BYPASS,
				input -> Files.copy(content, input, StandardCopyOption.REPLACE_EXISTING),
				output -> {
					copyToStream(output, outputStream);
					return null;
				});
	}

	/**
	 * 文件转换为指定格式并写入输出流
	 *
	 * @param source       源文件
	 * @param targetFormat 目标格式
	 * @param outputStream 输出流
	 */
	public void convert(Path source, String targetFormat, OutputStream outputStream) {
		convert(source, targetFormat, outputStream, CacheMode.USE);
	}

	/**
	 * 文件转换为指定格式并写入输出流，可指定缓存模式
	 *
	 * @param source       源文件
	 * @param targetFormat 目标格式
	 * @param outputStream 输出流
	 * @param cacheMode    缓存模式，{@link CacheMode#REFRESH} 强制重转并覆盖缓存
	 */
	public void convert(Path source, String targetFormat, OutputStream outputStream, CacheMode cacheMode) {
		Path readable = requireSource(source);
		if (outputStream == null) {
			throw new IllegalArgumentException("outputStream 不能为 null");
		}
		execute(requireFileName(readable), targetFormat, readable, cacheMode,
				input -> Files.copy(readable, input, StandardCopyOption.REPLACE_EXISTING),
				output -> {
					copyToStream(output, outputStream);
					return null;
				});
	}

	/**
	 * 文件转换为指定格式并写入目标文件，自动创建父目录
	 * <p>
	 * 目标格式必须与源文档同模块：Writer 只能导出 doc/docx/odt/rtf/txt/html/pdf，
	 * Calc 只能导出 xls/xlsx/ods/html/pdf，Impress 只能导出 ppt/pptx/odp/pdf。
	 * 跨模块（如 xlsx → docx、pdf → docx）会抛 {@link IllegalArgumentException}，
	 * 并在消息里说明源模块可用的格式；这类转换 LibreOffice 本身做不到。
	 *
	 * @param source       源文件
	 * @param targetFormat 目标格式，如 {@code pdf}、{@code docx:MS Word 2007 XML}
	 * @param target       目标文件
	 */
	public void convert(Path source, String targetFormat, Path target) {
		convert(source, targetFormat, target, CacheMode.USE);
	}

	/**
	 * 文件转换为指定格式并写入目标文件，可指定缓存模式
	 *
	 * @param source       源文件
	 * @param targetFormat 目标格式
	 * @param target       目标文件
	 * @param cacheMode    缓存模式，{@link CacheMode#REFRESH} 强制重转并覆盖缓存
	 */
	public void convert(Path source, String targetFormat, Path target, CacheMode cacheMode) {
		Path readable = requireSource(source);
		Path absoluteTarget = requireTarget(target);
		Path parent = absoluteTarget.getParent();
		if (parent != null) {
			try {
				Files.createDirectories(parent);
			} catch (IOException e) {
				throw new LibreOfficeException("无法创建目标目录：" + parent, e);
			}
		}
		execute(requireFileName(readable), targetFormat, readable, cacheMode,
				input -> Files.copy(readable, input, StandardCopyOption.REPLACE_EXISTING),
				output -> {
					Files.copy(output, absoluteTarget, StandardCopyOption.REPLACE_EXISTING);
					return null;
				});
	}

	/**
	 * 转换为指定格式，返回字节数组
	 *
	 * @param content  文档内容
	 * @param fileName 文件名，需带扩展名
	 * @param format   内置导出格式
	 *
	 * @return 转换结果
	 */
	public byte[] convert(byte[] content, String fileName, LibreOfficeExportFormat format) {
		return convert(content, fileName, requireFormat(format));
	}

	/**
	 * 转换为指定格式并写入输出流
	 *
	 * @param content      文档内容
	 * @param fileName     文件名，需带扩展名
	 * @param format       内置导出格式
	 * @param outputStream 输出流
	 */
	public void convert(byte[] content, String fileName, LibreOfficeExportFormat format, OutputStream outputStream) {
		convert(content, fileName, requireFormat(format), outputStream);
	}

	/**
	 * 转换为指定格式并写入输出流
	 *
	 * @param content      文档内容
	 * @param fileName     文件名，需带扩展名
	 * @param format       内置导出格式
	 * @param outputStream 输出流
	 */
	public void convert(InputStream content, String fileName, LibreOfficeExportFormat format, OutputStream outputStream) {
		convert(content, fileName, requireFormat(format), outputStream);
	}

	/**
	 * 文件转换为指定格式并写入输出流
	 *
	 * @param source       源文件
	 * @param format       内置导出格式
	 * @param outputStream 输出流
	 */
	public void convert(Path source, LibreOfficeExportFormat format, OutputStream outputStream) {
		convert(source, requireFormat(format), outputStream);
	}

	/**
	 * 文件转换为指定格式并写入输出流，可指定缓存模式
	 *
	 * @param source       源文件
	 * @param format       内置导出格式
	 * @param outputStream 输出流
	 * @param cacheMode    缓存模式
	 */
	public void convert(Path source, LibreOfficeExportFormat format, OutputStream outputStream, CacheMode cacheMode) {
		convert(source, requireFormat(format), outputStream, cacheMode);
	}

	/**
	 * 文件转换为指定格式并写入目标文件
	 * <p>
	 * 枚举里的格式同样受模块限制：{@link LibreOfficeExportFormat#DOCX} 只能从 Writer 文档转，
	 * {@link LibreOfficeExportFormat#XLSX} 只能从 Calc 文档转，PDF 则任何模块都能转。
	 * 不匹配时抛 {@link IllegalArgumentException}，不会真正启动 soffice。
	 *
	 * @param source 源文件
	 * @param format 内置导出格式
	 * @param target 目标文件
	 *
	 * @throws IllegalArgumentException 目标格式与源文档模块不匹配
	 */
	public void convert(Path source, LibreOfficeExportFormat format, Path target) {
		convert(source, requireFormat(format), target);
	}

	/**
	 * 文件转换为指定格式并写入目标文件，可指定缓存模式
	 *
	 * @param source    源文件
	 * @param format    内置导出格式
	 * @param target    目标文件
	 * @param cacheMode 缓存模式
	 *
	 * @throws IllegalArgumentException 目标格式与源文档模块不匹配
	 */
	public void convert(Path source, LibreOfficeExportFormat format, Path target, CacheMode cacheMode) {
		convert(source, requireFormat(format), target, cacheMode);
	}

	/**
	 * 关闭客户端，停止缓存清理线程并清理临时目录
	 * <p>
	 * 缓存目录里的文件不会被删除，下次启动仍然可以直接复用。
	 */
	@Override
	public void close() {
		if (!closed.compareAndSet(false, true)) {
			return;
		}
		ScheduledExecutorService cleaner = cacheCleaner;
		if (cleaner != null) {
			cleaner.shutdownNow();
		}
		Path root = workRoot;
		if (root != null) {
			deleteQuietly(root);
		}
	}

	// ------------------------------------------------------------------ 缓存

	/**
	 * 是否启用了转换缓存
	 */
	public boolean isCacheEnabled() {
		return cache != null;
	}

	/**
	 * 缓存根目录，未启用缓存时为 null
	 */
	public Path getCacheDirectory() {
		return cache == null ? null : cache.getRoot().getParent();
	}

	/**
	 * 缓存命中次数
	 */
	public long getCacheHits() {
		return cache == null ? 0L : cache.getHits();
	}

	/**
	 * 缓存未命中次数
	 */
	public long getCacheMisses() {
		return cache == null ? 0L : cache.getMisses();
	}

	/**
	 * 缓存写入次数
	 */
	public long getCacheWrites() {
		return cache == null ? 0L : cache.getWrites();
	}

	/**
	 * 缓存清理删除的条目数
	 */
	public long getCacheEvictions() {
		return cache == null ? 0L : cache.getEvictions();
	}

	/**
	 * 缓存读写失败次数，失败不影响转换本身
	 */
	public long getCacheFailures() {
		return cache == null ? 0L : cache.getFailures();
	}

	/**
	 * 清空所有缓存
	 *
	 * @return 删除的条目数，未启用缓存返回 0
	 */
	public int clearCache() {
		return cache == null ? 0 : cache.clear();
	}

	/**
	 * 立即执行一次空闲清理，不受调度周期限制
	 *
	 * @return 删除的条目数，未开启清理返回 0
	 */
	public int cleanExpiredCache() {
		return cache == null ? 0 : cache.cleanExpired();
	}

	// -------------------------------------------------------------------- 内部

	/**
	 * 转换主流程：查缓存 → 写输入 → 执行转换 → 回填缓存 → 交出结果文件
	 * <p>
	 * 缓存命中时不启动 soffice、不占并发槽位，连 LibreOffice 是否安装都不检查。
	 *
	 * @param fileName     源文件名，用于识别扩展名
	 * @param targetFormat 目标格式
	 * @param sourceFile   源文件，非文件入参（流、byte[]）为 null，不参与缓存
	 * @param cacheMode    缓存模式
	 * @param feeder       把输入写到临时文件
	 * @param reader       读取转换结果
	 *
	 * @return reader 的返回值
	 */
	private <T> T execute(String fileName, String targetFormat, Path sourceFile, CacheMode cacheMode,
			InputFeeder feeder, ResultReader<T> reader) {
		ensureOpen();
		String sourceName = requireFileName(fileName);
		String sourceExtension = extension(sourceName);
		if (sourceExtension.isEmpty()) {
			throw new IllegalArgumentException("fileName 必须包含扩展名，例如 report.docx：" + fileName);
		}
		String format = normalizeFormat(targetFormat);
		LibreOfficeExportFormat knownFormat = LibreOfficeExportFormat.ofFormat(format);
		if (knownFormat != null) {
			requireSupportedExport(sourceName, knownFormat);
		}

		long startNanos = System.nanoTime();
		ConversionCache cacheRef = this.cache;
		CacheMode mode = cacheMode == null ? CacheMode.USE : cacheMode;
		boolean cacheable = cacheRef != null && sourceFile != null && mode != CacheMode.BYPASS;
		String inputFilter = inputFilters.get(sourceExtension);
		String cacheKey = null;
		if (cacheable) {
			try {
				// 只算一次：未命中后回填复用，大文件不必重复哈希
				cacheKey = cacheRef.key(sourceFile, format, inputFilter);
			} catch (IOException | RuntimeException e) {
				// 源文件读不了，交给后续流程报错；本次不参与缓存
				cacheable = false;
			}
		}

		if (cacheable && mode != CacheMode.REFRESH) {
			Path cached = cacheRef.lookup(cacheKey, format);
			if (cached != null) {
				try {
					T result = reader.read(cached);
					publish(LibreOfficeProgressEvent.Stage.COMPLETED, sourceName, format,
							sizeQuietly(sourceFile), startNanos, null, true);
					return result;
				} catch (IOException e) {
					// 缓存文件被清理或权限变化，降级为正常转换
				}
			}
		}

		publish(LibreOfficeProgressEvent.Stage.QUEUED, sourceName, format, -1, startNanos, null);

		ConversionTask task = null;
		Path profile = null;
		boolean queued = false;
		try {
			Path soffice = requireExecutable();
			if (!queue.tryEnter()) {
				throw new LibreOfficeQueueFullException(queueFullMessage());
			}
			queued = true;
			task = newTask(sourceExtension, format);
			profile = acquireProfile();
			publish(LibreOfficeProgressEvent.Stage.PREPARING, sourceName, format, -1, startNanos, null);
			try {
				feeder.feed(task.inputFile);
			} catch (IOException e) {
				throw new LibreOfficeException("读取输入文档失败：" + e.getMessage(), e);
			}

			long sourceBytes = sizeQuietly(task.inputFile);
			publish(LibreOfficeProgressEvent.Stage.CONVERTING, sourceName, format, sourceBytes, startNanos, null);
			Runnable heartbeat = heartbeat(sourceName, format, sourceBytes, startNanos);
			executeTask(task, soffice, format, profile, heartbeat);

			if (cacheable) {
				cacheRef.store(cacheKey, sourceFile, format, inputFilter, task.outputFile);
			}

			T result;
			try {
				result = reader.read(task.outputFile);
			} catch (IOException e) {
				throw new LibreOfficeException("写出转换结果失败：" + e.getMessage(), e);
			}
			publish(LibreOfficeProgressEvent.Stage.COMPLETED, sourceName, format, sourceBytes, startNanos, null);
			return result;
		} catch (RuntimeException | Error e) {
			publish(LibreOfficeProgressEvent.Stage.FAILED, sourceName, format, -1, startNanos, e);
			throw e;
		} finally {
			if (queued) {
				queue.exit();
			}
			if (profile != null && task != null) {
				releaseProfile(profile, task.reusable);
			}
			if (task != null) {
				deleteQuietly(task.directory);
			}
		}
	}

	/**
	 * 队列已满时的提示，数字都取当前真实值，方便线上判断该调并发还是该扩容
	 */
	private String queueFullMessage() {
		return "转换队列已满：在途任务已达上限 " + queue.limit()
				+ "（并发 " + maxConcurrency + " + 等待队列 " + queueCapacity + "），当前在途 " + queue.pending()
				+ "。请稍后重试、调大 queueCapacity，或在上游限制提交并发。";
	}

	/**
	 * 当前等待队列长度上限，-1 表示不限制
	 */
	public int getQueueCapacity() {
		return queueCapacity;
	}

	/**
	 * 当前在途任务数（正在转换 + 等待槽位）
	 */
	public int getPendingConversions() {
		return queue.pending();
	}

	/**
	 * 发布进度事件，监听器为空时直接返回
	 * <p>
	 * 监听器抛出的异常一律吞掉：进度回调不该成为转换失败的原因。
	 */
	private void publish(LibreOfficeProgressEvent.Stage stage, String sourceName, String format,
			long sourceBytes, long startNanos, Throwable error) {
		publish(stage, sourceName, format, sourceBytes, startNanos, error, false);
	}

	/**
	 * 发布进度事件，{@code fromCache} 标记结果是否来自缓存
	 */
	private void publish(LibreOfficeProgressEvent.Stage stage, String sourceName, String format,
			long sourceBytes, long startNanos, Throwable error, boolean fromCache) {
		LibreOfficeProgressListener listener = this.progressListener;
		if (listener == null) {
			return;
		}
		LibreOfficeProgressEvent event = new LibreOfficeProgressEvent(stage, sourceName, format, sourceBytes,
				Duration.ofNanos(System.nanoTime() - startNanos), timeout, error, fromCache);
		try {
			listener.onProgress(event);
		} catch (RuntimeException ignored) {
			// 回调异常不影响转换
		}
	}

	/**
	 * 心跳：转换期间每秒发一次 CONVERTING 事件，让调用方知道进程还活着
	 */
	private Runnable heartbeat(String sourceName, String format, long sourceBytes, long startNanos) {
		if (progressListener == null) {
			return () -> {
			};
		}
		long[] lastNanos = {startNanos};
		return () -> {
			long now = System.nanoTime();
			if (now - lastNanos[0] >= HEARTBEAT_NANOS) {
				lastNanos[0] = now;
				publish(LibreOfficeProgressEvent.Stage.CONVERTING, sourceName, format, sourceBytes, startNanos, null);
			}
		};
	}

	private static long sizeQuietly(Path file) {
		try {
			return Files.size(file);
		} catch (IOException e) {
			return -1L;
		}
	}

	private ConversionTask newTask(String sourceExtension, String targetFormat) {
		Path root = workRoot();
		String id = UUID.randomUUID().toString();
		String baseName = id.replace("-", "");
		Path directory = root.resolve("task-" + id);
		// 临时文件统一用 ASCII 名称，避免非 ASCII 参数在部分环境下的编码问题
		ConversionTask task = new ConversionTask(
				directory,
				directory.resolve("in").resolve(baseName + "." + sourceExtension),
				directory.resolve("out").resolve(baseName + "." + targetExtension(targetFormat)));
		try {
			Files.createDirectories(task.inputFile.getParent());
			Files.createDirectories(task.outputFile.getParent());
		} catch (IOException e) {
			deleteQuietly(directory);
			throw new LibreOfficeException("无法创建转换临时目录：" + directory, e);
		}
		return task;
	}

	private void executeTask(ConversionTask task, Path soffice, String format, Path profile, Runnable heartbeat) {
		List<String> command = buildCommand(soffice, task.inputFile, task.outputFile.getParent(), format, profile);
		ProcessResult result = run(command, task.directory, task.logFile, heartbeat);

		if (result.timedOut) {
			task.reusable = false;
			throw new LibreOfficeException("LibreOffice 转换超时（" + timeout.toSeconds() + " 秒），已终止进程");
		}
		if (result.exitCode != 0) {
			throw new LibreOfficeException("LibreOffice 转换失败（退出码 " + result.exitCode + "）：" + result.summary());
		}
		if (!awaitOutput(task.outputFile, heartbeat)) {
			throw new LibreOfficeException("LibreOffice 未生成输出文件：" + result.summary());
		}
	}

	List<String> buildCommand(Path soffice, Path inputFile, Path outputDirectory, String targetFormat, Path profile) {
		List<String> command = new ArrayList<>();
		command.add(soffice.toString());
		command.addAll(HEADLESS_ARGS);
		command.add("-env:UserInstallation=" + profile.toUri());

		String inputFilter = inputFilters.get(extension(inputFile.getFileName().toString()));
		if (inputFilter != null && !inputFilter.isBlank()) {
			command.add("--infilter=" + inputFilter);
		}

		command.add("--convert-to");
		command.add(targetFormat);
		command.add("--outdir");
		command.add(outputDirectory.toString());
		command.add(inputFile.toString());
		return command;
	}

	private ProcessResult run(List<String> command, Path workingDirectory, Path logFile, Runnable heartbeat) {
		Process process;
		try {
			process = new ProcessBuilder(command)
					.directory(workingDirectory.toFile())
					.redirectErrorStream(true)
					.redirectOutput(logFile.toFile())
					.start();
		} catch (IOException e) {
			throw new LibreOfficeException("无法启动 LibreOffice：" + executable
					+ "，请检查安装与执行权限：" + e.getMessage(), e);
		}

		long deadline = System.nanoTime() + timeout.toNanos();
		boolean finished;
		try {
			finished = process.waitFor(POLL_MILLIS, TimeUnit.MILLISECONDS);
			// 轮询等待，期间发心跳：CLI 没有百分比，但至少能告诉调用方进程还活着
			while (!finished && System.nanoTime() < deadline) {
				heartbeat.run();
				finished = process.waitFor(POLL_MILLIS, TimeUnit.MILLISECONDS);
			}
		} catch (InterruptedException e) {
			terminate(process);
			Thread.currentThread().interrupt();
			throw new LibreOfficeException("等待 LibreOffice 转换时被中断", e);
		}

		if (!finished) {
			terminate(process);
			return new ProcessResult(-1, readLog(logFile), true);
		}
		return new ProcessResult(process.exitValue(), readLog(logFile), false);
	}

	/**
	 * 终止进程及其子进程。soffice 会派生子进程，只杀父进程可能留下孤儿进程。
	 */
	private static void terminate(Process process) {
		process.descendants().forEach(ProcessHandle::destroyForcibly);
		process.destroyForcibly();
		try {
			process.waitFor(5, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	/**
	 * 读取转换日志，最多读 LOG_LIMIT 字节，避免异常情况下日志过大
	 */
	private static String readLog(Path logFile) {
		if (!Files.isRegularFile(logFile)) {
			return "";
		}
		try (InputStream in = Files.newInputStream(logFile)) {
			byte[] buffer = new byte[LOG_LIMIT];
			int total = 0;
			int read;
			while (total < buffer.length && (read = in.read(buffer, total, buffer.length - total)) > 0) {
				total += read;
			}
			String text = new String(buffer, 0, total, StandardCharsets.UTF_8).trim();
			boolean truncated = in.read() >= 0;
			return truncated ? text + "..." : text;
		} catch (IOException e) {
			return "";
		}
	}

	/**
	 * 等待输出文件生成。正常情况进程退出时文件已写完，这里额外留一点缓冲，
	 * 兼容 Windows 上 soffice.exe 启动器提前返回、由子进程落盘的情况。
	 */
	private static boolean awaitOutput(Path outputFile, Runnable heartbeat) {
		long deadline = System.nanoTime() + OUTPUT_GRACE.toNanos();
		while (true) {
			try {
				if (Files.isRegularFile(outputFile) && Files.size(outputFile) > 0L) {
					return true;
				}
			} catch (IOException ignored) {
				// 文件仍在写入，继续等待
			}
			if (System.nanoTime() >= deadline) {
				return false;
			}
			heartbeat.run();
			try {
				Thread.sleep(100L);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return false;
			}
		}
	}

	/**
	 * 按固定缓冲把文件写到输出流，不关闭输出流
	 */
	static void copyToStream(Path file, OutputStream outputStream) throws IOException {
		try (InputStream in = Files.newInputStream(file)) {
			in.transferTo(outputStream);
		}
		outputStream.flush();
	}

	private Path requireExecutable() {
		Path current = executable;
		if (current == null) {
			throw new LibreOfficeException("未找到 LibreOffice（soffice）。请先安装 LibreOffice，"
					+ "或通过 builder().executable(...) 指定路径，或设置环境变量 LIBREOFFICE_HOME / SOFFICE_PATH。");
		}
		if (!Files.isRegularFile(current)) {
			throw new LibreOfficeException("LibreOffice 可执行文件不存在：" + current
					+ "，请检查安装路径或通过 builder().executable(...) 重新指定。");
		}
		return current;
	}

	/**
	 * 校验目标格式能否由源文档的模块导出
	 * <p>
	 * LibreOffice 的导出过滤器绑定在模块上（Writer / Calc / Impress / Draw），
	 * 跨模块组合（xlsx → docx、pdf → docx）没有对应过滤器，一定会失败。
	 * 这里在启动 soffice 之前就拦住，避免白起一个进程、拿一句看不懂的
	 * {@code Error Area:Io Class:Write Code:16} 回来。
	 * <p>
	 * 扩展名识别不出模块时不做限制，交给 LibreOffice 自己判断。
	 *
	 * @param sourceName 源文件名，用于识别模块
	 * @param format     目标格式
	 */
	private static void requireSupportedExport(String sourceName, LibreOfficeExportFormat format) {
		LibreOfficeDocumentType sourceType = LibreOfficeDocumentType.ofFileName(sourceName);
		if (sourceType == LibreOfficeDocumentType.UNKNOWN || sourceType.supports(format)) {
			return;
		}
		StringBuilder message = new StringBuilder()
				.append("不能把 ").append(sourceName)
				.append("（").append(sourceType.getDescription()).append("）导出为 ")
				.append(format.name()).append("（").append(format.getDescription()).append("）：")
				.append("LibreOffice 的导出过滤器与打开文档的模块绑定，只能同模块内互转或导出 PDF。")
				.append("该模块可导出：")
				.append(sourceType.supportedFormats()).append("。");
		if (sourceType == LibreOfficeDocumentType.DRAW) {
			message.append("PDF 在 LibreOffice 中按图形文档打开，页面是图形对象，")
					.append("转 Word / Excel / PPT 需要 OCR 或专业的 PDF 转换工具。");
		}
		if (format == LibreOfficeExportFormat.HTML && sourceType == LibreOfficeDocumentType.IMPRESS) {
			message.append("Impress 的 HTML 导出过滤器是 impress_html_Export，")
					.append("需要时请显式传 \"html:impress_html_Export\"。");
		}
		throw new IllegalArgumentException(message.toString());
	}

	private void ensureOpen() {
		if (closed.get()) {
			throw new IllegalStateException("LibreOfficeClient 已关闭");
		}
	}

	private Path workRoot() {
		Path root = workRoot;
		if (root == null) {
			synchronized (initLock) {
				root = workRoot;
				if (root == null) {
					try {
						// 必须是绝对路径：进程的工作目录被设成任务目录，相对路径会被解析到错误位置
						Path base = tempDirectory.toAbsolutePath().normalize();
						root = Files.createDirectories(base.resolve("common-utils-libreoffice-" + UUID.randomUUID()));
					} catch (IOException e) {
						throw new LibreOfficeException("无法创建 LibreOffice 临时目录：" + tempDirectory, e);
					}
					workRoot = root;
				}
			}
		}
		return root;
	}

	private BlockingQueue<Path> profiles() {
		BlockingQueue<Path> queue = profiles;
		if (queue == null) {
			synchronized (initLock) {
				queue = profiles;
				if (queue == null) {
					Path root = workRoot();
					queue = new LinkedBlockingQueue<>();
					for (int i = 0; i < maxConcurrency; i++) {
						Path profile = root.resolve("profile-" + i);
						try {
							Files.createDirectories(profile);
						} catch (IOException e) {
							throw new LibreOfficeException("无法创建 LibreOffice 用户配置目录：" + profile, e);
						}
						queue.offer(profile);
					}
					profiles = queue;
				}
			}
		}
		return queue;
	}

	private Path acquireProfile() {
		try {
			return profiles().take();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new LibreOfficeException("等待 LibreOffice 转换槽位时被中断", e);
		}
	}

	private void releaseProfile(Path profile, boolean reusable) {
		if (!reusable) {
			// 进程被强杀后 profile 可能残留锁文件，丢弃重建
			deleteQuietly(profile);
		}
		profiles().offer(profile);
	}

	private static Path requireSource(Path source) {
		if (source == null) {
			throw new IllegalArgumentException("source 不能为 null");
		}
		if (!Files.isRegularFile(source) || !Files.isReadable(source)) {
			throw new IllegalArgumentException("source 不是可读文件：" + source);
		}
		return source;
	}

	private static Path requireTarget(Path target) {
		if (target == null) {
			throw new IllegalArgumentException("target 不能为 null");
		}
		return target.toAbsolutePath();
	}

	private static String requireFormat(LibreOfficeExportFormat format) {
		if (format == null) {
			throw new IllegalArgumentException("format 不能为 null");
		}
		return format.argument();
	}

	private static String requireFileName(Path source) {
		Path fileName = source.getFileName();
		if (fileName == null) {
			throw new IllegalArgumentException("source 必须是文件：" + source);
		}
		return fileName.toString();
	}

	private static String requireFileName(String fileName) {
		if (fileName == null || fileName.isBlank()) {
			throw new IllegalArgumentException("fileName 不能为空");
		}
		String name = fileName.trim();
		try {
			Path simpleName = Paths.get(name).getFileName();
			return simpleName == null ? name : simpleName.toString();
		} catch (InvalidPathException e) {
			throw new IllegalArgumentException("fileName 非法：" + fileName, e);
		}
	}

	static String normalizeFormat(String targetFormat) {
		if (targetFormat == null || targetFormat.isBlank()) {
			throw new IllegalArgumentException("targetFormat 不能为空");
		}
		String format = targetFormat.trim();
		if (format.indexOf('/') >= 0 || format.indexOf('\\') >= 0) {
			throw new IllegalArgumentException("targetFormat 不能包含路径分隔符：" + targetFormat);
		}
		int colon = format.indexOf(':');
		String extension = (colon < 0 ? format : format.substring(0, colon)).toLowerCase(Locale.ROOT);
		if (extension.isEmpty()) {
			throw new IllegalArgumentException("targetFormat 非法：" + targetFormat);
		}
		return colon < 0 ? extension : extension + format.substring(colon);
	}

	private static String targetExtension(String targetFormat) {
		int colon = targetFormat.indexOf(':');
		return colon < 0 ? targetFormat : targetFormat.substring(0, colon);
	}

	private static String extension(String fileName) {
		int dot = fileName.lastIndexOf('.');
		return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
	}

	static void deleteQuietly(Path path) {
		if (path == null || !Files.exists(path)) {
			return;
		}
		try {
			Files.walkFileTree(path, new SimpleFileVisitor<>() {
				@Override
				public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
					Files.deleteIfExists(file);
					return FileVisitResult.CONTINUE;
				}

				@Override
				public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
					Files.deleteIfExists(dir);
					return FileVisitResult.CONTINUE;
				}
			});
		} catch (IOException ignored) {
			// 临时文件清理失败不影响主流程
		}
	}

	/**
	 * 把输入写到临时文件
	 */
	@FunctionalInterface
	private interface InputFeeder {

		void feed(Path inputFile) throws IOException;
	}

	/**
	 * 读取转换结果
	 */
	@FunctionalInterface
	private interface ResultReader<T> {

		T read(Path outputFile) throws IOException;
	}

	/**
	 * 单次转换的临时目录与文件
	 */
	private static final class ConversionTask {

		private final Path directory;

		private final Path inputFile;

		private final Path outputFile;

		private final Path logFile;

		/**
		 * 进程被强杀后用户配置目录可能损坏，标记为不可复用
		 */
		private boolean reusable = true;

		private ConversionTask(Path directory, Path inputFile, Path outputFile) {
			this.directory = directory;
			this.inputFile = inputFile;
			this.outputFile = outputFile;
			this.logFile = directory.resolve("soffice.log");
		}
	}

	/**
	 * 转换进程结果
	 */
	private record ProcessResult(int exitCode, String log, boolean timedOut) {

		String summary() {
			String text = log == null ? "" : log.strip();
			return text.isEmpty() ? "无输出" : text;
		}
	}

	/**
	 * LibreOffice 客户端构建器
	 */
	public static final class Builder {

		private Path executable = LibreOfficeFinder.find().orElse(null);

		private Duration timeout = Duration.ofMinutes(2);

		private int maxConcurrency = 1;

		private int queueCapacity = ConversionQueue.UNLIMITED;

		private Path tempDirectory = Paths.get(System.getProperty("java.io.tmpdir"));

		private final Map<String, String> inputFilters = new LinkedHashMap<>();

		private LibreOfficeProgressListener progressListener;

		private Path cacheDirectory;

		private CacheStrategy cacheStrategy = CacheStrategy.AUTO;

		private long cacheHashThreshold = 64L * 1024 * 1024;

		private Duration cacheTtl;

		private boolean cacheCleanupEnabled;

		private Duration cacheMaxIdle = Duration.ofDays(30);

		private Duration cacheCleanupInterval = Duration.ofHours(1);

		private Builder() {
			// CSV / TSV 必须显式指定导入参数，否则 headless 下可能停在导入向导
			for (LibreOfficeInputFilter filter : LibreOfficeInputFilter.defaults()) {
				inputFilters.put(filter.getExtension(), filter.filterSpec());
			}
		}

		/**
		 * 指定 soffice 可执行文件
		 */
		public Builder executable(Path executable) {
			this.executable = executable;
			return this;
		}

		/**
		 * 指定 soffice 可执行文件
		 */
		public Builder executable(File executable) {
			this.executable = executable == null ? null : executable.toPath();
			return this;
		}

		/**
		 * 指定 soffice 可执行文件路径，空字符串表示自动查找
		 */
		public Builder executable(String executable) {
			if (executable == null || executable.isBlank()) {
				this.executable = LibreOfficeFinder.find().orElse(null);
				return this;
			}
			try {
				this.executable = Paths.get(executable.trim());
			} catch (InvalidPathException e) {
				throw new IllegalArgumentException("可执行文件路径非法：" + executable, e);
			}
			return this;
		}

		/**
		 * 单次转换超时时间
		 */
		public Builder timeout(Duration timeout) {
			if (timeout == null || timeout.isNegative() || timeout.isZero()) {
				throw new IllegalArgumentException("timeout 必须大于 0");
			}
			this.timeout = timeout;
			return this;
		}

		/**
		 * 单次转换超时时间
		 */
		public Builder timeout(long value, TimeUnit unit) {
			return timeout(Duration.of(value, unit.toChronoUnit()));
		}

		/**
		 * 同时运行的最大转换进程数，默认 1
		 */
		public Builder maxConcurrency(int maxConcurrency) {
			if (maxConcurrency < 1) {
				throw new IllegalArgumentException("maxConcurrency 必须大于 0");
			}
			this.maxConcurrency = maxConcurrency;
			return this;
		}

		/**
		 * 等待队列上限，默认 {@code -1} 表示不限制
		 * <p>
		 * 在途任务（正在转换 + 等待槽位）超过 {@code maxConcurrency + queueCapacity} 时，
		 * 新任务立即抛 {@link LibreOfficeQueueFullException}，不再无限排队。
		 * 设为 0 表示“只允许占满并发槽位，不允许排队”，适合 Web 场景快速失败。
		 *
		 * @param queueCapacity 等待队列长度，-1 表示不限制
		 */
		public Builder queueCapacity(int queueCapacity) {
			if (queueCapacity < ConversionQueue.UNLIMITED) {
				throw new IllegalArgumentException("queueCapacity 必须大于等于 -1（-1 表示不限制）");
			}
			this.queueCapacity = queueCapacity;
			return this;
		}

		/**
		 * 临时文件根目录，默认系统临时目录
		 */
		public Builder tempDirectory(Path tempDirectory) {
			if (tempDirectory == null) {
				throw new IllegalArgumentException("tempDirectory 不能为 null");
			}
			this.tempDirectory = tempDirectory;
			return this;
		}

		/**
		 * 自定义某类扩展名的导入过滤器，如 csv
		 *
		 * @param extension  扩展名，不带点
		 * @param filterSpec 完整过滤参数，如 {@code Text - txt - csv (StarCalc):44,34,76,1}
		 */
		public Builder inputFilter(String extension, String filterSpec) {
			if (extension == null || extension.isBlank() || filterSpec == null || filterSpec.isBlank()) {
				throw new IllegalArgumentException("extension 与 filterSpec 不能为空");
			}
			this.inputFilters.put(extension.toLowerCase(Locale.ROOT).replace(".", ""), filterSpec);
			return this;
		}

		/**
		 * 使用内置导入过滤器
		 *
		 * @param filter 内置过滤器
		 */
		public Builder inputFilter(LibreOfficeInputFilter filter) {
			if (filter == null) {
				throw new IllegalArgumentException("filter 不能为 null");
			}
			this.inputFilters.put(filter.getExtension(), filter.filterSpec());
			return this;
		}

		/**
		 * 批量启用内置导入过滤器
		 *
		 * @param filters 内置过滤器
		 */
		public Builder inputFilters(LibreOfficeInputFilter... filters) {
			if (filters == null) {
				throw new IllegalArgumentException("filters 不能为 null");
			}
			for (LibreOfficeInputFilter filter : filters) {
				inputFilter(filter);
			}
			return this;
		}

		/**
		 * 转换进度回调，默认不回调
		 * <p>
		 * CLI 没有百分比可读，回调给的是阶段变化（受理 / 准备 / 转换中 / 完成 / 失败）
		 * 加转换期间每秒一次心跳，用来做日志、控制台进度或推送给前端。
		 * 现成的控制台实现：{@code LibreOfficeProgressListener.console()}。
		 *
		 * @param progressListener 进度回调，传 null 表示关闭
		 */
		public Builder progressListener(LibreOfficeProgressListener progressListener) {
			this.progressListener = progressListener;
			return this;
		}

		/**
		 * 缓存目录，不配置则不启用缓存
		 * <p>
		 * 缓存只对 {@code Path} 入参生效，{@code byte[]} 与流不参与缓存。
		 *
		 * @param cacheDirectory 缓存根目录，不存在会自动创建
		 */
		public Builder cacheDirectory(Path cacheDirectory) {
			this.cacheDirectory = cacheDirectory;
			return this;
		}

		/**
		 * 缓存目录，不配置则不启用缓存
		 */
		public Builder cacheDirectory(File cacheDirectory) {
			this.cacheDirectory = cacheDirectory == null ? null : cacheDirectory.toPath();
			return this;
		}

		/**
		 * 源文件身份计算方式，默认 {@link CacheStrategy#AUTO}
		 * <p>
		 * {@code CONTENT} 按内容哈希——换路径、改名都能命中，但大文件每次都要算一遍；
		 * {@code PATH} 按路径 + 大小 + 修改时间——快，但文件被替换成同样大小的内容不会失效；
		 * {@code AUTO} 小于阈值用内容哈希，超过用路径。
		 */
		public Builder cacheStrategy(CacheStrategy cacheStrategy) {
			if (cacheStrategy == null) {
				throw new IllegalArgumentException("cacheStrategy 不能为 null");
			}
			this.cacheStrategy = cacheStrategy;
			return this;
		}

		/**
		 * {@link CacheStrategy#AUTO} 下按内容哈希的最大文件大小，超过改用路径，默认 64MB
		 *
		 * @param bytes 阈值，单位字节
		 */
		public Builder cacheHashThreshold(long bytes) {
			if (bytes <= 0) {
				throw new IllegalArgumentException("cacheHashThreshold 必须大于 0");
			}
			this.cacheHashThreshold = bytes;
			return this;
		}

		/**
		 * 缓存有效期，从写入时间算起，超时后重新转换，默认不限制
		 * <p>
		 * 和空闲清理是两回事：TTL 到点必失效，空闲清理只在显式开启后删除长期没人用的条目。
		 *
		 * @param cacheTtl 有效期，传 null 表示不限制
		 */
		public Builder cacheTtl(Duration cacheTtl) {
			if (cacheTtl != null && (cacheTtl.isNegative() || cacheTtl.isZero())) {
				throw new IllegalArgumentException("cacheTtl 必须大于 0");
			}
			this.cacheTtl = cacheTtl;
			return this;
		}

		/**
		 * 是否开启空闲缓存自动清理，默认关闭
		 * <p>
		 * 开启后由守护线程按 {@link #cacheCleanupInterval(Duration)} 周期扫描，
		 * 超过 {@link #cacheMaxIdle(Duration)} 未被使用的条目会被删除。
		 * 必须同时配置 {@link #cacheDirectory(Path)} 才有意义。
		 */
		public Builder cacheCleanupEnabled(boolean cacheCleanupEnabled) {
			this.cacheCleanupEnabled = cacheCleanupEnabled;
			return this;
		}

		/**
		 * 空闲多久算过期，默认 30 天，仅开启清理后生效
		 */
		public Builder cacheMaxIdle(Duration cacheMaxIdle) {
			if (cacheMaxIdle == null || cacheMaxIdle.isNegative() || cacheMaxIdle.isZero()) {
				throw new IllegalArgumentException("cacheMaxIdle 必须大于 0");
			}
			this.cacheMaxIdle = cacheMaxIdle;
			return this;
		}

		/**
		 * 清理扫描周期，默认 1 小时，仅开启清理后生效
		 */
		public Builder cacheCleanupInterval(Duration cacheCleanupInterval) {
			if (cacheCleanupInterval == null || cacheCleanupInterval.isNegative() || cacheCleanupInterval.isZero()) {
				throw new IllegalArgumentException("cacheCleanupInterval 必须大于 0");
			}
			this.cacheCleanupInterval = cacheCleanupInterval;
			return this;
		}

		public LibreOfficeClient build() {
			if (cacheCleanupEnabled && cacheDirectory == null) {
				throw new IllegalArgumentException("开启缓存清理前必须先配置 cacheDirectory");
			}
			return new LibreOfficeClient(this);
		}
	}
}
