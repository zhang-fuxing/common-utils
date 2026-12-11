package com.github.zhangfuxing.office.libreoffice;

import java.util.Locale;
import java.util.Set;

/**
 * LibreOffice 内置导出格式
 * <p>
 * 对应 {@code --convert-to 格式:过滤器:选项} 的取值。doc / docx / xls / xlsx / ppt / pptx 这类
 * Office 格式可以只写扩展名，但不同版本、不同变体（模板、PDF/A）对应不同过滤器，
 * 写死过滤器能保证输出格式稳定，不受 LibreOffice 默认映射调整的影响。
 * <p>
 * <b>格式与文档模块是绑定的</b>：导出过滤器属于某个模块，只能导出该模块的文档。
 * 也就是说，这个枚举不是“任意格式随便转”，而是“同模块内换格式，或者导出 PDF”：
 * <pre>
 * Writer（doc/docx/odt/rtf/txt）  → DOC、DOCX、ODT、RTF、TXT、HTML、PDF
 * Calc（xls/xlsx/ods/csv）        → XLS、XLSX、ODS、HTML、PDF
 * Impress（ppt/pptx/odp）         → PPT、PPTX、ODP、PDF
 * Draw（pdf/odg/png…）            → PDF（PDF 在 LibreOffice 里按图形文档打开，转不了 Word）
 * </pre>
 * 跨模块的组合（xlsx → docx、pptx → xlsx、pdf → docx）在 LibreOffice 里没有对应过滤器，
 * 调用时会抛出 {@link IllegalArgumentException}，不会白跑一次进程再失败。
 * <p>
 * 另外，{@code writer_pdf_Export} 只适用于 Writer，{@code calc_pdf_Export} 只适用于 Calc，
 * {@code impress_pdf_Export} 只适用于 Impress，所以 PDF 不指定过滤器名，
 * 交给 LibreOffice 按打开的文档类型自动选择。HTML 也是同样的处理：Writer 会选
 * {@code HTML (StarWriter)}，Calc 会选 {@code HTML (StarCalc)}。Impress 的 HTML 导出
 * 用的是另一个过滤器 {@code impress_html_Export}，通用写法选不中，所以不在枚举范围内。
 * <p>
 * 导入侧不需要这些过滤器：doc / docx / xls / xlsx / ppt / pptx 由 LibreOffice 按扩展名和
 * 文件内容自动识别，强行指定反而容易用错模块。文本类导入见 {@link LibreOfficeInputFilter}，
 * 模块识别见 {@link LibreOfficeDocumentType}。
 *
 * @author 张福兴
 * @version 1.0
 * @date 2026/12/10
 * @email zhangfuxing1010@163.com
 */
public enum LibreOfficeExportFormat {

	/**
	 * PDF，过滤器由文档类型决定（Writer / Calc / Impress 各不相同），所有模块都可导出
	 */
	PDF("pdf", null, null, "PDF，由 LibreOffice 按文档类型选择导出过滤器", (LibreOfficeDocumentType) null),

	/**
	 * HTML 网页，UTF-8，Writer 与 Calc 可导出
	 * <p>
	 * 不指定过滤器名，由 LibreOffice 按文档类型选择 {@code HTML (StarWriter)} 或
	 * {@code HTML (StarCalc)}。Writer 文档里的图片会另存为同目录的
	 * {@code <文件名>_html_*.png}，只取 HTML 本体时图片会缺失；表格类文档没有这个问题。
	 */
	HTML("html", null, null, "HTML 网页，UTF-8，Writer 与 Calc 可导出",
			Set.of(LibreOfficeDocumentType.WRITER, LibreOfficeDocumentType.CALC)),

	/**
	 * Word 97-2003 文档，仅 Writer 模块可导出
	 */
	DOC("doc", "MS Word 97", null, "Word 97-2003 文档", LibreOfficeDocumentType.WRITER),

	/**
	 * Word 2007+ 文档，仅 Writer 模块可导出
	 */
	DOCX("docx", "MS Word 2007 XML", null, "Word 2007+ 文档", LibreOfficeDocumentType.WRITER),

	/**
	 * Excel 97-2003 工作簿，仅 Calc 模块可导出
	 */
	XLS("xls", "MS Excel 97", null, "Excel 97-2003 工作簿", LibreOfficeDocumentType.CALC),

	/**
	 * Excel 2007+ 工作簿，仅 Calc 模块可导出
	 */
	XLSX("xlsx", "Calc MS Excel 2007 XML", null, "Excel 2007+ 工作簿", LibreOfficeDocumentType.CALC),

	/**
	 * PowerPoint 97-2003 演示文稿，仅 Impress 模块可导出
	 */
	PPT("ppt", "MS PowerPoint 97", null, "PowerPoint 97-2003 演示文稿", LibreOfficeDocumentType.IMPRESS),

	/**
	 * PowerPoint 2007+ 演示文稿，仅 Impress 模块可导出
	 */
	PPTX("pptx", "Impress MS PowerPoint 2007 XML", null, "PowerPoint 2007+ 演示文稿",
			LibreOfficeDocumentType.IMPRESS),

	/**
	 * OpenDocument 文本文档，仅 Writer 模块可导出
	 */
	ODT("odt", "writer8", null, "OpenDocument 文本文档", LibreOfficeDocumentType.WRITER),

	/**
	 * OpenDocument 电子表格，仅 Calc 模块可导出
	 */
	ODS("ods", "calc8", null, "OpenDocument 电子表格", LibreOfficeDocumentType.CALC),

	/**
	 * OpenDocument 演示文稿，仅 Impress 模块可导出
	 */
	ODP("odp", "impress8", null, "OpenDocument 演示文稿", LibreOfficeDocumentType.IMPRESS),

	/**
	 * RTF 文档，仅 Writer 模块可导出
	 */
	RTF("rtf", "Rich Text Format", null, "RTF 文档", LibreOfficeDocumentType.WRITER),

	/**
	 * 纯文本，UTF-8，仅 Writer 模块可导出
	 */
	TXT("txt", "Text (encoded)", "UTF8", "纯文本，UTF-8", LibreOfficeDocumentType.WRITER);

	private final String format;

	private final String filterName;

	private final String filterOptions;

	private final String description;

	/**
	 * 可导出本格式的模块，空集合表示不限制（PDF 由各模块自行实现）
	 */
	private final Set<LibreOfficeDocumentType> documentTypes;

	LibreOfficeExportFormat(String format, String filterName, String filterOptions, String description,
			LibreOfficeDocumentType documentType) {
		this(format, filterName, filterOptions, description,
				documentType == null ? Set.of() : Set.of(documentType));
	}

	LibreOfficeExportFormat(String format, String filterName, String filterOptions, String description,
			Set<LibreOfficeDocumentType> documentTypes) {
		this.format = format;
		this.filterName = filterName;
		this.filterOptions = filterOptions;
		this.description = description;
		this.documentTypes = Set.copyOf(documentTypes);
	}

	/**
	 * 目标格式的扩展名
	 */
	public String getFormat() {
		return format;
	}

	/**
	 * 导出过滤器名称，为 null 表示交给 LibreOffice 按文档类型选择
	 */
	public String getFilterName() {
		return filterName;
	}

	/**
	 * 导出过滤器选项，为 null 表示使用过滤器默认值
	 */
	public String getFilterOptions() {
		return filterOptions;
	}

	/**
	 * 说明
	 */
	public String getDescription() {
		return description;
	}

	/**
	 * 导出该格式所需的文档模块，null 表示不限模块，或该格式可由多个模块导出
	 * <p>
	 * 多模块的情况（如 HTML）请用 {@link #getDocumentTypes()} 判断。
	 */
	public LibreOfficeDocumentType getDocumentType() {
		return documentTypes.size() == 1 ? documentTypes.iterator().next() : null;
	}

	/**
	 * 可导出本格式的模块集合，空集合表示不限模块
	 */
	public Set<LibreOfficeDocumentType> getDocumentTypes() {
		return documentTypes;
	}

	/**
	 * 判断某个模块的文档能否导出成本格式
	 *
	 * @param type 源文档模块
	 *
	 * @return 能否导出
	 */
	public boolean isSupportedBy(LibreOfficeDocumentType type) {
		return documentTypes.isEmpty() || documentTypes.contains(type);
	}

	/**
	 * 按格式名查找枚举，兼容 {@code pdf}、{@code PDF}、{@code pdf:writer_pdf_Export} 这些写法
	 *
	 * @param format 格式名，可带过滤器和选项
	 *
	 * @return 对应的枚举，不是内置格式时返回 null
	 */
	public static LibreOfficeExportFormat ofFormat(String format) {
		if (format == null) {
			return null;
		}
		String base = format.trim();
		int colon = base.indexOf(':');
		if (colon >= 0) {
			base = base.substring(0, colon);
		}
		base = base.trim().toLowerCase(Locale.ROOT);
		if (base.isEmpty()) {
			return null;
		}
		for (LibreOfficeExportFormat value : values()) {
			if (value.format.equals(base)) {
				return value;
			}
		}
		return null;
	}

	/**
	 * 拼出 {@code --convert-to} 的取值：{@code 格式}、{@code 格式:过滤器} 或 {@code 格式:过滤器:选项}
	 */
	public String argument() {
		if (filterName == null) {
			return format;
		}
		if (filterOptions == null) {
			return format + ":" + filterName;
		}
		return format + ":" + filterName + ":" + filterOptions;
	}
}
