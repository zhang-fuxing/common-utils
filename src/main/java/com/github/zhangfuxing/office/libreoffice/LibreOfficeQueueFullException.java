package com.github.zhangfuxing.office.libreoffice;

import java.io.Serial;

/**
 * 转换队列已满异常
 * <p>
 * 同时提交的转换任务超过「运行中 + 等待队列」上限时抛出。
 * 这是快速失败信号：说明当前负载已饱和，调用方应该稍后重试、返回 503，
 * 或者调大 {@code maxConcurrency} / {@code queueCapacity}。
 * <p>
 * 默认不限制队列长度，不会抛这个异常；只有显式配置了 {@code queueCapacity} 才可能出现。
 *
 * @author 张福兴
 * @version 1.0
 * @date 2026/12/11
 * @email zhangfuxing1010@163.com
 */
public class LibreOfficeQueueFullException extends LibreOfficeException {

	@Serial
	private static final long serialVersionUID = 1L;

	public LibreOfficeQueueFullException(String message) {
		super(message);
	}
}
