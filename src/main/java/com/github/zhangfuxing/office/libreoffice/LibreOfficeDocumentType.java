package com.github.zhangfuxing.office.libreoffice;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * LibreOffice 文档类型（模块）
 * <p>
 * 同一份文件在 LibreOffice 里由哪个模块打开，决定了它能导出成什么格式：
 * 导出过滤器是绑在模块上的，Writer 的 {@code MS Word 2007 XML} 给 Calc 用会直接失败。
 * 所以“能不能转”实际上等价于“源文件和目标格式是否属于同一个模块”，或者目标格式是不是 PDF
 * （PDF 由各模块自己的 pdf 导出过滤器实现，因此任何模块都能转 PDF）。
 * <p>
 * 几个容易踩的点：
 * <ul>
 *     <li><b>PDF 属于 Draw</b>：LibreOffice 打开 PDF 时按图形文档处理，页面变成图形对象，
 *     因此 PDF 只能再导出图形类格式（ODG、PNG 等），不能变成可编辑的 Word / Excel / PPT</li>
 *     <li><b>跨模块一律不行</b>：xlsx → docx、pptx → xlsx 这类转换在 LibreOffice 里没有对应过滤器，
 *     无论怎么写参数都做不到，需要先转成 PDF 再换工具处理</li>
 *     <li>扩展名识别不出模块时不拦截，交给 LibreOffice 自己判断</li>
 * </ul>
 *
 * @author 张福兴
 * @version 1.0
 * @date 2026/12/10
 * @email zhangfuxing1010@163.com
 */
public enum LibreOfficeDocumentType {

	/**
	 * 文字处理模块，对应 doc / docx / odt / rtf / txt 等
	 */
	WRITER("Writer 文字文档", Set.of(
			"doc", "docx", "docm", "dot", "dotx", "odt", "ott", "fodt", "rtf", "txt", "wps")),

	/**
	 * 电子表格模块，对应 xls / xlsx / ods / csv 等
	 */
	CALC("Calc 电子表格", Set.of(
			"xls", "xlsx", "xlsm", "xlt", "xltx", "ods", "ots", "fods", "csv", "tsv")),

	/**
	 * 演示文稿模块，对应 ppt / pptx / odp 等
	 */
	IMPRESS("Impress 演示文稿", Set.of(
			"ppt", "pptx", "pptm", "pps", "ppsx", "odp", "otp", "fodp")),

	/**
	 * 图形模块，PDF 和各类图片都由它打开
	 */
	DRAW("Draw 图形文档", Set.of(
			"odg", "otg", "fodg", "pdf", "svg", "png", "jpg", "jpeg", "bmp", "gif",
			"tif", "tiff", "emf", "wmf")),

	/**
	 * 扩展名无法识别
	 */
	UNKNOWN("未知类型", Set.of());

	private final String description;

	private final Set<String> extensions;

	LibreOfficeDocumentType(String description, Set<String> extensions) {
		this.description = description;
		this.extensions = extensions;
	}

	/**
	 * 模块说明，如 {@code Calc 电子表格}
	 */
	public String getDescription() {
		return description;
	}

	/**
	 * 该模块对应的文件扩展名，全部小写
	 */
	public Set<String> getExtensions() {
		return extensions;
	}

	/**
	 * 判断某个导出格式能否由本模块导出
	 *
	 * @param format 导出格式
	 *
	 * @return 能否导出
	 */
	public boolean supports(LibreOfficeExportFormat format) {
		return format != null && format.isSupportedBy(this);
	}

	/**
	 * 本模块可导出的内置格式，用顿号连接，如 {@code XLS、XLSX、ODS、PDF}
	 */
	public String supportedFormats() {
		if (this == UNKNOWN) {
			return "无";
		}
		List<String> formats = new ArrayList<>();
		for (LibreOfficeExportFormat format : LibreOfficeExportFormat.values()) {
			if (format.isSupportedBy(this)) {
				formats.add(format.name());
			}
		}
		return formats.isEmpty() ? "无" : String.join("、", formats);
	}

	/**
	 * 按文件扩展名识别模块
	 *
	 * @param extension 扩展名，可带前导点，大小写不敏感
	 *
	 * @return 识别结果，识别不出时返回 {@link #UNKNOWN}
	 */
	public static LibreOfficeDocumentType ofExtension(String extension) {
		if (extension == null) {
			return UNKNOWN;
		}
		String normalized = extension.trim().toLowerCase(Locale.ROOT);
		if (normalized.startsWith(".")) {
			normalized = normalized.substring(1);
		}
		if (normalized.isEmpty()) {
			return UNKNOWN;
		}
		for (LibreOfficeDocumentType type : values()) {
			if (type.extensions.contains(normalized)) {
				return type;
			}
		}
		return UNKNOWN;
	}

	/**
	 * 按文件名识别模块
	 *
	 * @param fileName 文件名或路径
	 *
	 * @return 识别结果，没有扩展名或识别不出时返回 {@link #UNKNOWN}
	 */
	public static LibreOfficeDocumentType ofFileName(String fileName) {
		if (fileName == null) {
			return UNKNOWN;
		}
		int dot = fileName.lastIndexOf('.');
		if (dot < 0 || dot == fileName.length() - 1) {
			return UNKNOWN;
		}
		return ofExtension(fileName.substring(dot + 1));
	}
}
