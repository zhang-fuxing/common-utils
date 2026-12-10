package com.github.zhangfuxing.office.libreoffice;

import java.util.List;
import java.util.Locale;

/**
 * LibreOffice 内置导入过滤器
 * <p>
 * 用于 {@code --infilter} 参数。headless 模式下部分文本格式不给导入参数会停在导入向导，
 * 或者按系统默认编码解析导致乱码，这里把常用组合固化成枚举。
 * <p>
 * 过滤器写法的含义（以 CSV 为例）：
 * <pre>
 * Text - txt - csv (StarCalc):44,34,76,1
 * └────── 过滤器名称 ──────┘ └─ 选项 ─┘
 *                            │  │  │  └─ 从第 1 行开始读取
 *                            │  │  └──── 字符集 76 = UTF-8
 *                            │  └─────── 文本分隔符 34 = 双引号
 *                            └────────── 字段分隔符 44 = 逗号
 * </pre>
 * 需要其他组合时用 {@code builder().inputFilter("扩展名", "完整过滤器")} 自定义。
 *
 * @author 张福兴
 * @version 1.0
 * @date 2026/12/10
 * @email zhangfuxing1010@163.com
 */
public enum LibreOfficeInputFilter {

	/**
	 * 逗号分隔的 CSV，UTF-8
	 */
	CSV("csv", "Text - txt - csv (StarCalc)", "44,34,76,1",
			"逗号分隔，双引号包裹，UTF-8"),

	/**
	 * 分号分隔的 CSV，欧洲区域 Excel 导出的 csv 常见这种格式
	 */
	CSV_SEMICOLON("csv", "Text - txt - csv (StarCalc)", "59,34,76,1",
			"分号分隔，双引号包裹，UTF-8"),

	/**
	 * 制表符分隔的 TSV，UTF-8
	 */
	TSV("tsv", "Text - txt - csv (StarCalc)", "9,34,76,1",
			"制表符分隔，双引号包裹，UTF-8");

	private final String extension;

	private final String filterName;

	private final String filterOptions;

	private final String description;

	LibreOfficeInputFilter(String extension, String filterName, String filterOptions, String description) {
		this.extension = extension;
		this.filterName = filterName;
		this.filterOptions = filterOptions;
		this.description = description;
	}

	/**
	 * 适用的文件扩展名，不带点
	 */
	public String getExtension() {
		return extension;
	}

	/**
	 * 过滤器名称
	 */
	public String getFilterName() {
		return filterName;
	}

	/**
	 * 过滤器选项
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
	 * 完整的 --infilter 取值，格式为 {@code 过滤器名称:选项}
	 */
	public String filterSpec() {
		return filterName + ":" + filterOptions;
	}

	/**
	 * 按扩展名取默认过滤器，没有内置时返回 null
	 *
	 * @param extension 扩展名，可带点，忽略大小写
	 */
	public static LibreOfficeInputFilter ofExtension(String extension) {
		if (extension == null || extension.isBlank()) {
			return null;
		}
		String normalized = extension.toLowerCase(Locale.ROOT).replace(".", "").trim();
		for (LibreOfficeInputFilter filter : values()) {
			if (filter.extension.equals(normalized)) {
				return filter;
			}
		}
		return null;
	}

	/**
	 * 客户端默认启用的过滤器
	 */
	public static List<LibreOfficeInputFilter> defaults() {
		return List.of(CSV, TSV);
	}
}
