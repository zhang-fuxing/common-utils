package com.github.zhangfuxing.office.libreoffice;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * 支持多文档合并的客户端（装饰器）
 * <p>
 * 本身不做转换，把转换全部委托给被装饰的 {@link LibreOfficeConverter}，
 * 只在其上追加“多个文档合成一个 PDF”的能力。这样：
 * <ul>
 *     <li>不需要合并功能的使用方，继续直接用 {@link LibreOfficeClient}，不引任何额外依赖</li>
 *     <li>需要合并的使用方，包一层即可，原有转换方法全部透传</li>
 * </ul>
 * 合并依赖 Apache PDFBox（{@code org.apache.pdfbox:pdfbox}，<b>可选依赖</b>），
 * 只有真正调用 {@code mergeToPdf} 时才需要它在 classpath 上。
 * <p>
 * 用法：
 * <pre>{@code
 * // 只要转换
 * LibreOfficeConverter converter = LibreOfficeClient.create();
 *
 * // 需要合并
 * MergeableLibreOfficeClient client = new MergeableLibreOfficeClient(converter);
 * client.mergeToPdf(List.of(
 *         Paths.get("a.docx"),
 *         Paths.get("b.xlsx"),   // 非 PDF 会先转成 PDF
 *         Paths.get("c.pdf")     // 已经是 PDF 的直接参与合并
 * ), Paths.get("合并.pdf"));
 * }</pre>
 * <p>
 * 合并只做页面的顺序拼接：各文档的页眉页脚、页码各自独立，不会自动连续编号；
 * 页面尺寸按原样保留（A4 和 Letter 混排时每页大小不同）。
 *
 * @author 张福兴
 * @version 1.0
 * @date 2026/12/10
 * @email zhangfuxing1010@163.com
 */
public class MergeableLibreOfficeClient implements LibreOfficeConverter {

	private static final String PDF_EXTENSION = "pdf";

	private final LibreOfficeConverter delegate;

	/**
	 * 装饰一个转换客户端
	 *
	 * @param delegate 被装饰的转换客户端
	 */
	public MergeableLibreOfficeClient(LibreOfficeConverter delegate) {
		if (delegate == null) {
			throw new IllegalArgumentException("delegate 不能为 null");
		}
		this.delegate = delegate;
	}

	/**
	 * 装饰一个转换客户端
	 *
	 * @param delegate 被装饰的转换客户端
	 */
	public static MergeableLibreOfficeClient wrap(LibreOfficeConverter delegate) {
		return new MergeableLibreOfficeClient(delegate);
	}

	/**
	 * 被装饰的客户端
	 */
	public LibreOfficeConverter getDelegate() {
		return delegate;
	}

	// -------------------------------------------------------------------- 合并

	/**
	 * 多个文档合并成一个 PDF
	 * <p>
	 * 非 PDF 文档先用被装饰的客户端转成 PDF，再按传入顺序拼接。
	 *
	 * @param sources 文档列表，顺序即结果页序
	 * @param target  目标 PDF
	 */
	public void mergeToPdf(List<Path> sources, Path target) {
		Path[] normalized = validate(sources, target);
		Path workDirectory = null;
		try {
			List<Path> pdfFiles = new ArrayList<>(normalized.length);
			for (int i = 0; i < normalized.length; i++) {
				Path source = normalized[i];
				if (isPdf(source)) {
					pdfFiles.add(source);
					continue;
				}
				if (workDirectory == null) {
					workDirectory = Files.createTempDirectory("common-utils-merge-");
				}
				// 转换结果放在独立临时目录，避免和源文件重名
				Path pdf = workDirectory.resolve(String.format("%03d.pdf", i));
				delegate.convertToPdf(source, pdf);
				pdfFiles.add(pdf);
			}
			PdfMergeSupport.merge(pdfFiles, target);
		} catch (IOException e) {
			throw new LibreOfficeException("合并 PDF 失败：" + e.getMessage(), e);
		} finally {
			LibreOfficeClient.deleteQuietly(workDirectory);
		}
	}

	/**
	 * 多个文档合并成一个 PDF 并写入输出流，不关闭输出流
	 *
	 * @param sources      文档列表，顺序即结果页序
	 * @param outputStream 输出流
	 */
	public void mergeToPdf(List<Path> sources, OutputStream outputStream) {
		if (outputStream == null) {
			throw new IllegalArgumentException("outputStream 不能为 null");
		}
		Path tempFile = null;
		try {
			tempFile = Files.createTempFile("common-utils-merge-", ".pdf");
			mergeToPdf(sources, tempFile);
			LibreOfficeClient.copyToStream(tempFile, outputStream);
		} catch (IOException e) {
			throw new LibreOfficeException("写出合并结果失败：" + e.getMessage(), e);
		} finally {
			LibreOfficeClient.deleteQuietly(tempFile);
		}
	}

	/**
	 * 多个文档合并成一个 PDF，返回字节数组
	 * <p>
	 * 结果整体在内存里，超大文档请用文件或流的方式。
	 *
	 * @param sources 文档列表，顺序即结果页序
	 *
	 * @return PDF 内容
	 */
	public byte[] mergeToPdf(List<Path> sources) {
		Path tempFile = null;
		try {
			tempFile = Files.createTempFile("common-utils-merge-", ".pdf");
			mergeToPdf(sources, tempFile);
			return Files.readAllBytes(tempFile);
		} catch (IOException e) {
			throw new LibreOfficeException("读取合并结果失败：" + e.getMessage(), e);
		} finally {
			LibreOfficeClient.deleteQuietly(tempFile);
		}
	}

	// -------------------------------------------------------------------- 转换，全部委托

	@Override
	public boolean isAvailable() {
		return delegate.isAvailable();
	}

	@Override
	public Path getExecutable() {
		return delegate.getExecutable();
	}

	@Override
	public Duration getTimeout() {
		return delegate.getTimeout();
	}

	@Override
	public int getMaxConcurrency() {
		return delegate.getMaxConcurrency();
	}

	@Override
	public byte[] convertToPdf(byte[] content, String fileName) {
		return delegate.convertToPdf(content, fileName);
	}

	@Override
	public void convertToPdf(byte[] content, String fileName, OutputStream outputStream) {
		delegate.convertToPdf(content, fileName, outputStream);
	}

	@Override
	public void convertToPdf(InputStream content, String fileName, OutputStream outputStream) {
		delegate.convertToPdf(content, fileName, outputStream);
	}

	@Override
	public void convertToPdf(File source, OutputStream outputStream) {
		delegate.convertToPdf(source, outputStream);
	}

	@Override
	public void convertToPdf(Path source, OutputStream outputStream) {
		delegate.convertToPdf(source, outputStream);
	}

	@Override
	public void convertToPdf(File source, File target) {
		delegate.convertToPdf(source, target);
	}

	@Override
	public void convertToPdf(Path source, Path target) {
		delegate.convertToPdf(source, target);
	}

	@Override
	public byte[] convert(byte[] content, String fileName, String targetFormat) {
		return delegate.convert(content, fileName, targetFormat);
	}

	@Override
	public void convert(byte[] content, String fileName, String targetFormat, OutputStream outputStream) {
		delegate.convert(content, fileName, targetFormat, outputStream);
	}

	@Override
	public void convert(InputStream content, String fileName, String targetFormat, OutputStream outputStream) {
		delegate.convert(content, fileName, targetFormat, outputStream);
	}

	@Override
	public byte[] convert(byte[] content, String fileName, LibreOfficeExportFormat format) {
		return delegate.convert(content, fileName, format);
	}

	@Override
	public void convert(byte[] content, String fileName, LibreOfficeExportFormat format, OutputStream outputStream) {
		delegate.convert(content, fileName, format, outputStream);
	}

	@Override
	public void convert(InputStream content, String fileName, LibreOfficeExportFormat format, OutputStream outputStream) {
		delegate.convert(content, fileName, format, outputStream);
	}

	@Override
	public void convert(Path source, LibreOfficeExportFormat format, OutputStream outputStream) {
		delegate.convert(source, format, outputStream);
	}

	@Override
	public void convert(Path source, LibreOfficeExportFormat format, Path target) {
		delegate.convert(source, format, target);
	}

	@Override
	public void convert(Path source, String targetFormat, OutputStream outputStream) {
		delegate.convert(source, targetFormat, outputStream);
	}

	@Override
	public void convert(Path source, String targetFormat, Path target) {
		delegate.convert(source, targetFormat, target);
	}

	/**
	 * 关闭装饰器，同时关闭被装饰的客户端
	 */
	@Override
	public void close() {
		delegate.close();
	}

	// -------------------------------------------------------------------- 内部

	private static Path[] validate(List<Path> sources, Path target) {
		if (sources == null || sources.isEmpty()) {
			throw new IllegalArgumentException("sources 不能为空");
		}
		if (target == null) {
			throw new IllegalArgumentException("target 不能为 null");
		}
		Path[] normalized = new Path[sources.size()];
		for (int i = 0; i < sources.size(); i++) {
			Path source = sources.get(i);
			if (source == null) {
				throw new IllegalArgumentException("第 " + (i + 1) + " 个文档为 null");
			}
			Path absolute = source.toAbsolutePath().normalize();
			if (!Files.isRegularFile(absolute) || !Files.isReadable(absolute)) {
				throw new IllegalArgumentException("第 " + (i + 1) + " 个文档不是可读文件：" + source);
			}
			normalized[i] = absolute;
		}
		return normalized;
	}

	private static boolean isPdf(Path source) {
		Path fileName = source.getFileName();
		if (fileName == null) {
			return false;
		}
		String name = fileName.toString();
		int dot = name.lastIndexOf('.');
		return dot >= 0 && PDF_EXTENSION.equalsIgnoreCase(name.substring(dot + 1));
	}

	/**
	 * 便捷入口：自动创建基础客户端并包一层合并能力
	 */
	public static MergeableLibreOfficeClient create() {
		return new MergeableLibreOfficeClient(LibreOfficeClient.create());
	}

	/**
	 * 便捷入口：指定 soffice 路径
	 *
	 * @param executable soffice 可执行文件
	 */
	public static MergeableLibreOfficeClient create(String executable) {
		return new MergeableLibreOfficeClient(LibreOfficeClient.builder().executable(executable).build());
	}

	/**
	 * 便捷入口：指定 soffice 路径
	 *
	 * @param executable soffice 可执行文件
	 */
	public static MergeableLibreOfficeClient create(Path executable) {
		return new MergeableLibreOfficeClient(LibreOfficeClient.builder().executable(executable).build());
	}
}
