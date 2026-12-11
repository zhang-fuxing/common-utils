package com.github.zhangfuxing.office.libreoffice;

/**
 * 缓存源文件身份策略
 * <p>
 * 缓存键需要判断“两次转换是不是同一份源文件”，这里定义三种判断方式：
 * <ul>
 *     <li>{@link #CONTENT}：读文件内容算 SHA-256。最准，文件改名、复制到别处都能命中；
 *     代价是多读一遍文件，几百 MB 的文档会有明显 IO</li>
 *     <li>{@link #PATH}：绝对路径 + 文件大小 + 修改时间。不读内容，最快；
 *     但文件换路径就不命中，原地覆盖靠大小和修改时间区分</li>
 *     <li>{@link #AUTO}：文件不超过阈值时用 {@code CONTENT}，超过用 {@code PATH}，
 *     兼顾准确度和开销</li>
 * </ul>
 * 无论哪种策略，缓存键里都会带目标格式、导入过滤器参数和 soffice 可执行文件指纹，
 * 所以换格式、换 CSV 分隔符、升级 LibreOffice 都会自然失效。
 *
 * @author 张福兴
 * @version 1.0
 * @date 2026/12/11
 * @email zhangfuxing1010@163.com
 */
public enum CacheStrategy {

	/**
	 * 按文件内容哈希
	 */
	CONTENT,

	/**
	 * 按路径 + 大小 + 修改时间
	 */
	PATH,

	/**
	 * 小文件按内容，大文件按路径
	 */
	AUTO
}
