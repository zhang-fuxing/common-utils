package com.github.zhangfuxing.office.libreoffice;

import java.io.Closeable;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Path;
import java.time.Duration;

/**
 * LibreOffice 文档转换能力
 * <p>
 * {@link LibreOfficeClient} 是基础实现，只做“一个文档进、一个文档出”的转换；
 * {@link MergeableLibreOfficeClient} 是装饰器，在不改动基础实现的前提下追加“多文档合并”能力。
 * <p>
 * 面向接口编程的好处是两者可以互换：
 * <pre>{@code
 * LibreOfficeConverter converter = LibreOfficeClient.create();
 *
 * // 需要合并时再包一层，原来的转换方法全部透传
 * MergeableLibreOfficeClient mergeable = new MergeableLibreOfficeClient(converter);
 * }</pre>
 * <p>
 * <b>格式边界（很重要）</b>：{@code convertToPdf} 对任何 LibreOffice 能打开的文档都可用；
 * 但 {@code convert(...)} 换格式时，目标格式必须与源文档属于同一个模块：
 * <pre>
 * Writer（doc/docx/odt/rtf/txt）   → doc、docx、odt、rtf、txt、pdf
 * Calc（xls/xlsx/ods/csv）         → xls、xlsx、ods、pdf
 * Impress（ppt/pptx/odp）          → ppt、pptx、odp、pdf
 * Draw（pdf/odg/png…）             → pdf
 * </pre>
 * 原因在于 LibreOffice 的导出过滤器绑定在模块上：{@code MS Word 2007 XML} 只有 Writer 能用，
 * Calc 拿它写文件会报 {@code Error Area:Io Class:Write Code:16}；PDF 则各模块都有自己的
 * pdf 导出过滤器，所以任何文档都能转 PDF。跨模块组合（xlsx → docx、pptx → xlsx、pdf → docx）
 * 在 LibreOffice 里无解，本库会在启动 soffice 之前抛 {@link IllegalArgumentException}，
 * 消息里给出源模块可用的格式，不会让你等一次注定失败的进程。
 * <p>
 * 模块识别与格式归属见 {@link LibreOfficeDocumentType} 和 {@link LibreOfficeExportFormat}。
 *
 * @author 张福兴
 * @version 1.0
 * @date 2026/12/10
 * @email zhangfuxing1010@163.com
 */
public interface LibreOfficeConverter extends Closeable {

	/**
	 * LibreOffice 是否可用
	 */
	boolean isAvailable();

	/**
	 * 当前使用的 soffice 路径，未找到时为 null
	 */
	Path getExecutable();

	/**
	 * 单次转换超时时间
	 */
	Duration getTimeout();

	/**
	 * 同时运行的最大转换进程数
	 */
	int getMaxConcurrency();

	/**
	 * 转换为 PDF，返回字节数组
	 *
	 * @param content  文档内容
	 * @param fileName 文件名，需带扩展名
	 *
	 * @return PDF 内容
	 */
	byte[] convertToPdf(byte[] content, String fileName);

	/**
	 * 转换为 PDF 并写入输出流
	 *
	 * @param content      文档内容
	 * @param fileName     文件名，需带扩展名
	 * @param outputStream 输出流
	 */
	void convertToPdf(byte[] content, String fileName, OutputStream outputStream);

	/**
	 * 转换为 PDF 并写入输出流
	 *
	 * @param content      文档内容
	 * @param fileName     文件名，需带扩展名
	 * @param outputStream 输出流
	 */
	void convertToPdf(InputStream content, String fileName, OutputStream outputStream);

	/**
	 * 文件转换为 PDF 并写入输出流
	 *
	 * @param source       源文件
	 * @param outputStream 输出流
	 */
	void convertToPdf(File source, OutputStream outputStream);

	/**
	 * 文件转换为 PDF 并写入输出流
	 *
	 * @param source       源文件
	 * @param outputStream 输出流
	 */
	void convertToPdf(Path source, OutputStream outputStream);

	/**
	 * 文件转换为 PDF 并写入目标文件
	 *
	 * @param source 源文件
	 * @param target 目标 PDF 文件
	 */
	void convertToPdf(File source, File target);

	/**
	 * 文件转换为 PDF 并写入目标文件
	 *
	 * @param source 源文件
	 * @param target 目标 PDF 文件
	 */
	void convertToPdf(Path source, Path target);

	/**
	 * 转换为指定格式，返回字节数组
	 *
	 * @param content      文档内容
	 * @param fileName     文件名，需带扩展名，决定源文档模块
	 * @param targetFormat 目标格式，需与源文档同模块，如 docx 文件用 {@code doc}
	 *
	 * @return 转换结果
	 *
	 * @throws IllegalArgumentException 目标格式与源文档模块不匹配（如 xlsx → docx）
	 */
	byte[] convert(byte[] content, String fileName, String targetFormat);

	/**
	 * 转换为指定格式并写入输出流
	 *
	 * @param content      文档内容
	 * @param fileName     文件名，需带扩展名
	 * @param targetFormat 目标格式，需与源文档同模块
	 * @param outputStream 输出流
	 *
	 * @throws IllegalArgumentException 目标格式与源文档模块不匹配
	 */
	void convert(byte[] content, String fileName, String targetFormat, OutputStream outputStream);

	/**
	 * 转换为指定格式并写入输出流
	 *
	 * @param content      文档内容
	 * @param fileName     文件名，需带扩展名
	 * @param targetFormat 目标格式，需与源文档同模块
	 * @param outputStream 输出流
	 *
	 * @throws IllegalArgumentException 目标格式与源文档模块不匹配
	 */
	void convert(InputStream content, String fileName, String targetFormat, OutputStream outputStream);

	/**
	 * 转换为指定格式，返回字节数组
	 *
	 * @param content  文档内容
	 * @param fileName 文件名，需带扩展名，决定源文档模块
	 * @param format   内置导出格式，需与源文档同模块
	 *
	 * @return 转换结果
	 *
	 * @throws IllegalArgumentException 目标格式与源文档模块不匹配
	 */
	byte[] convert(byte[] content, String fileName, LibreOfficeExportFormat format);

	/**
	 * 转换为指定格式并写入输出流
	 *
	 * @param content      文档内容
	 * @param fileName     文件名，需带扩展名
	 * @param format       内置导出格式，需与源文档同模块
	 * @param outputStream 输出流
	 *
	 * @throws IllegalArgumentException 目标格式与源文档模块不匹配
	 */
	void convert(byte[] content, String fileName, LibreOfficeExportFormat format, OutputStream outputStream);

	/**
	 * 转换为指定格式并写入输出流
	 *
	 * @param content      文档内容
	 * @param fileName     文件名，需带扩展名
	 * @param format       内置导出格式，需与源文档同模块
	 * @param outputStream 输出流
	 *
	 * @throws IllegalArgumentException 目标格式与源文档模块不匹配
	 */
	void convert(InputStream content, String fileName, LibreOfficeExportFormat format, OutputStream outputStream);

	/**
	 * 文件转换为指定格式并写入输出流
	 *
	 * @param source       源文件
	 * @param format       内置导出格式，需与源文件同模块
	 * @param outputStream 输出流
	 *
	 * @throws IllegalArgumentException 目标格式与源文档模块不匹配
	 */
	void convert(Path source, LibreOfficeExportFormat format, OutputStream outputStream);

	/**
	 * 文件转换为指定格式并写入目标文件
	 * <p>
	 * 目标格式必须与源文档同模块：Writer 只能导出 doc/docx/odt/rtf/txt/pdf，
	 * Calc 只能导出 xls/xlsx/ods/pdf，Impress 只能导出 ppt/pptx/odp/pdf。
	 *
	 * @param source 源文件
	 * @param format 内置导出格式
	 * @param target 目标文件
	 *
	 * @throws IllegalArgumentException 目标格式与源文档模块不匹配（如 xlsx → docx、pdf → docx）
	 */
	void convert(Path source, LibreOfficeExportFormat format, Path target);

	/**
	 * 文件转换为指定格式并写入输出流
	 *
	 * @param source       源文件
	 * @param targetFormat 目标格式，需与源文件同模块
	 * @param outputStream 输出流
	 *
	 * @throws IllegalArgumentException 目标格式与源文档模块不匹配
	 */
	void convert(Path source, String targetFormat, OutputStream outputStream);

	/**
	 * 文件转换为指定格式并写入目标文件
	 *
	 * @param source       源文件
	 * @param targetFormat 目标格式，需与源文件同模块
	 * @param target       目标文件
	 *
	 * @throws IllegalArgumentException 目标格式与源文档模块不匹配
	 */
	void convert(Path source, String targetFormat, Path target);

	/**
	 * 释放资源，清理临时目录
	 */
	@Override
	void close();
}
