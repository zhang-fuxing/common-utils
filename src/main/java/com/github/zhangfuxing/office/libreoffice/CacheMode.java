package com.github.zhangfuxing.office.libreoffice;

/**
 * 单次转换的缓存模式
 *
 * @author 张福兴
 * @version 1.0
 * @date 2026/12/11
 * @email zhangfuxing1010@163.com
 */
public enum CacheMode {

	/**
	 * 默认：命中缓存直接用；未命中则转换并回填缓存
	 */
	USE,

	/**
	 * 跳过读取，强制重新转换，并用新结果覆盖旧缓存
	 */
	REFRESH,

	/**
	 * 不读也不写缓存，纯透传
	 */
	BYPASS
}
