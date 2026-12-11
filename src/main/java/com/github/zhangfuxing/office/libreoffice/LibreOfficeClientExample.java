package com.github.zhangfuxing.office.libreoffice;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.List;
import java.util.Locale;

/**
 * {@link LibreOfficeClient} 使用示例
 * <p>
 * 这个类不是测试，而是一份可编译的用法说明：每种调用方式都放在独立方法里，
 * 需要时直接照着改。命令行运行：
 * <pre>{@code
 * java -cp common-utils.jar com.github.zhangfuxing.office.libreoffice.LibreOfficeClientExample report.docx report.pdf
 * java -cp common-utils.jar com.github.zhangfuxing.office.libreoffice.LibreOfficeClientExample data.csv data.xlsx
 * }</pre>
 * <p>
 * Spring Boot 环境不用自己创建客户端，容器里已经有 Bean（配置前缀 {@code libreoffice.config}）：
 * <pre>{@code
 * @Service
 * public class ReportService {
 *
 *     private final LibreOfficeClient client;
 *
 *     public ReportService(LibreOfficeClient client) {
 *         this.client = client;
 *     }
 *
 *     public void export(Path docx, OutputStream out) {
 *         client.convertToPdf(docx, out);
 *     }
 * }
 *
 * // application.yml
 * // libreoffice:
 * //   config:
 * //     executable: /usr/bin/soffice
 * //     timeout: 2m
 * //     max-concurrency: 2
 * //     cache-directory: /var/cache/libreoffice
 * //     cache-strategy: auto
 * //     cache-hash-threshold: 64MB
 * //     cache-cleanup-enabled: true
 * //     cache-max-idle: 30d
 * //     cache-cleanup-interval: 1h
 * }</pre>
 *
 * @author 张福兴
 * @version 1.0
 * @date 2026/12/10
 * @email zhangfuxing1010@163.com
 */
public final class LibreOfficeClientExample {

	private LibreOfficeClientExample() {
	}

	public static void main(String[] args) throws IOException {
		if (args.length < 2) {
			System.out.println("用法: LibreOfficeClientExample <源文件> <目标文件>");
			System.out.println("示例: LibreOfficeClientExample report.docx report.pdf");
			System.out.println("      LibreOfficeClientExample data.csv data.xlsx");
			return;
		}

		Path source = Paths.get(args[0]);
		Path target = Paths.get(args[1]);

		try (LibreOfficeClient client = LibreOfficeClient.create()) {
			if (!client.isAvailable()) {
				System.out.println("未找到 LibreOffice，请先安装，或用 builder().executable(...) 指定 soffice 路径");
				return;
			}

			long start = System.currentTimeMillis();
			client.convert(source, formatOf(target), target);
			System.out.printf("转换完成: %s -> %s，%d 字节，耗时 %d ms%n",
					source.getFileName(), target.getFileName(),
					Files.size(target), System.currentTimeMillis() - start);
		}
	}

	/**
	 * 最简用法：文件转 PDF，自动查找本机 LibreOffice
	 *
	 * @param docx 源文件，扩展名决定输入格式
	 * @param pdf  目标 PDF
	 */
	public static void fileToPdf(Path docx, Path pdf) {
		try (LibreOfficeClient client = LibreOfficeClient.create()) {
			client.convertToPdf(docx, pdf);
		}
	}

	/**
	 * 文件转 PDF 写入输出流，适合直接回写 HTTP 响应
	 * <p>
	 * 全程流式，不会把文档读进内存，输入流和输出流都不会被关闭。
	 *
	 * @param docx 源文件
	 * @param out  输出流，由调用方负责关闭
	 */
	public static void fileToStream(Path docx, OutputStream out) {
		try (LibreOfficeClient client = LibreOfficeClient.create()) {
			client.convertToPdf(docx, out);
		}
	}

	/**
	 * 带进度回调的转换
	 * <p>
	 * CLI 没有百分比，回调给的是阶段变化 + 每秒心跳；换成自己的实现就可以写日志、
	 * 推 SSE 或刷新前端进度条。这里用现成的控制台实现。
	 *
	 * @param docx 源文件
	 * @param pdf  目标 PDF
	 */
	public static void convertWithProgress(Path docx, Path pdf) {
		try (LibreOfficeClient client = LibreOfficeClient.builder()
				.progressListener(LibreOfficeProgressListener.console())
				.build()) {
			client.convertToPdf(docx, pdf);
		}
	}

	/**
	 * 内存中的文档转 PDF
	 * <p>
	 * byte[] 入参和返回值都意味着文档整体在内存里，大文件请改用 {@link #fileToStream(Path, OutputStream)}。
	 *
	 * @param docx 文档内容
	 * @param out  输出流
	 */
	public static void bytesToStream(byte[] docx, OutputStream out) {
		try (LibreOfficeClient client = LibreOfficeClient.create()) {
			// fileName 必须带扩展名，LibreOffice 靠它识别输入格式
			client.convertToPdf(docx, "report.docx", out);
		}
	}

	/**
	 * 输入流转 PDF 输出流
	 *
	 * @param in  文档输入流，读完为止，不会被关闭
	 * @param out 输出流，不会被关闭
	 */
	public static void streamToStream(InputStream in, OutputStream out) {
		try (LibreOfficeClient client = LibreOfficeClient.create()) {
			client.convertToPdf(in, "upload.docx", out);
		}
	}

	/**
	 * 转成指定格式，用内置导出格式枚举，不用记过滤器名
	 * <p>
	 * 注意：目标格式必须与源文档同模块。docx 属于 Writer，只能转 doc/docx/odt/rtf/txt/pdf；
	 * 想从 xlsx 转 docx 会在启动 soffice 前抛 {@link IllegalArgumentException}，
	 * 因为 LibreOffice 里没有这种导出过滤器。
	 *
	 * @param docx   源文件
	 * @param outDir 输出目录
	 */
	public static void toOtherFormats(Path docx, Path outDir) {
		try (LibreOfficeClient client = LibreOfficeClient.create()) {
			client.convert(docx, LibreOfficeExportFormat.DOCX, outDir.resolve("report.docx"));
			client.convert(docx, LibreOfficeExportFormat.DOC, outDir.resolve("report.doc"));
			client.convert(docx, LibreOfficeExportFormat.RTF, outDir.resolve("report.rtf"));
		}
	}

	/**
	 * 转 HTML，浏览器直接打开，适合宽表预览
	 * <p>
	 * Writer 与 Calc 都支持；Writer 文档里的图片会另存为同目录的 {@code <文件名>_html_*.png}，
	 * 转换结果只取 HTML 本体时图片会缺失，表格类文档没有这个问题。
	 *
	 * @param source 源文件，xlsx / docx / csv 等
	 * @param target 目标 HTML
	 */
	public static void toHtml(Path source, Path target) {
		try (LibreOfficeClient client = LibreOfficeClient.create()) {
			client.convert(source, LibreOfficeExportFormat.HTML, target);
		}
	}

	/**
	 * 自定义客户端：超时、并发、临时目录、导入过滤器
	 */
	public static LibreOfficeClient customClient() {
		return LibreOfficeClient.builder()
				// 默认自动查找；需要强制指定时打开这一行
				// .executable("C:/Program Files/LibreOffice/program/soffice.exe")
				// 单次转换超时，超时会杀掉进程树
				.timeout(Duration.ofMinutes(3))
				// 同时运行的转换进程数，一个 soffice 一次只能转一个文件
				.maxConcurrency(2)
				// 等待队列上限：-1 不限制（默认），0 表示不排队，超过立即抛 LibreOfficeQueueFullException
				.queueCapacity(4)
				// 临时目录，需可写，转换期间会占用约 2 倍文档大小的空间
				.tempDirectory(Paths.get(System.getProperty("java.io.tmpdir"), "libreoffice"))
				// CSV 默认已按 逗号/双引号/UTF-8 处理，分号分隔的换成 CSV_SEMICOLON
				.inputFilter(LibreOfficeInputFilter.CSV)
				.build();
	}

	/**
	 * 分批转换：一批文件转成同一种格式
	 *
	 * @param sources 源文件
	 * @param outDir  输出目录
	 * @param format  目标格式
	 */
	public static void convertAll(List<Path> sources, Path outDir, LibreOfficeExportFormat format) {
		try (LibreOfficeClient client = LibreOfficeClient.create()) {
			for (Path source : sources) {
				String name = source.getFileName().toString();
				int dot = name.lastIndexOf('.');
				String baseName = dot < 0 ? name : name.substring(0, dot);
				// 一批共用一个客户端，省掉重复查找可执行文件的开销
				client.convert(source, format, outDir.resolve(baseName + "." + format.getFormat()));
			}
		}
	}

	/**
	 * 多文档合并成一个 PDF
	 * <p>
	 * 合并能力由装饰器 {@link MergeableLibreOfficeClient} 提供，需要 classpath 中存在 PDFBox；
	 * 列表顺序就是合并后的页序，非 PDF 文档会先各自转成 PDF 再拼接。
	 *
	 * @param documents 文档列表，顺序即页序
	 * @param target    合并后的 PDF
	 */
	public static void mergeToPdf(List<Path> documents, Path target) {
		try (MergeableLibreOfficeClient client = new MergeableLibreOfficeClient(LibreOfficeClient.create())) {
			client.mergeToPdf(documents, target);
		}
	}

	/**
	 * 启用转换缓存的客户端
	 * <p>
	 * 相同的转换任务第二次直接拿上次的产物，不再启动 soffice。
	 * 这里同时开启了空闲清理：30 天没人用的缓存会被守护线程删掉，扫描周期 1 小时。
	 *
	 * @param cacheDirectory 缓存根目录，不存在会自动创建
	 */
	public static LibreOfficeClient cacheClient(Path cacheDirectory) {
		return LibreOfficeClient.builder()
				.cacheDirectory(cacheDirectory)
				// 默认 AUTO：小文件按内容哈希，大文件按路径 + 大小 + 修改时间
				.cacheStrategy(CacheStrategy.AUTO)
				// AUTO 下超过 64MB 就不再算哈希
				.cacheHashThreshold(64L * 1024 * 1024)
				// 缓存最长放 7 天，到点重转（不配则永不过期）
				.cacheTtl(Duration.ofDays(7))
				// 空闲清理默认关闭，必须显式开启
				.cacheCleanupEnabled(true)
				.cacheMaxIdle(Duration.ofDays(30))
				.cacheCleanupInterval(Duration.ofHours(1))
				.build();
	}

	/**
	 * 缓存命中的用法与统计
	 * <p>
	 * 第一次转换写入缓存，第二次命中；{@link CacheMode#REFRESH} 忽略旧缓存强制重转并刷新，
	 * {@link CacheMode#BYPASS} 这次既不读也不写。缓存只对 {@code Path} 入参生效。
	 *
	 * @param docx           源文件
	 * @param pdf            目标 PDF
	 * @param cacheDirectory 缓存目录
	 */
	public static void convertWithCache(Path docx, Path pdf, Path cacheDirectory) {
		try (LibreOfficeClient client = cacheClient(cacheDirectory)) {
			client.convertToPdf(docx, pdf);
			System.out.printf("命中 %d 次，未命中 %d 次，写入 %d 次%n",
					client.getCacheHits(), client.getCacheMisses(), client.getCacheWrites());

			// 源文件其实变了但不想等下次自然失效，强制重转
			client.convertToPdf(docx, pdf, CacheMode.REFRESH);

			// 一次性转换，不污染缓存
			client.convertToPdf(docx, pdf, CacheMode.BYPASS);
		}
	}

	/**
	 * 按目标文件扩展名推断 --convert-to 的格式
	 */
	private static String formatOf(Path target) {
		String name = target.getFileName().toString();
		int dot = name.lastIndexOf('.');
		return dot < 0 ? "pdf" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
	}
}
