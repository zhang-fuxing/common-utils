package com.github.zhangfuxing.office.libreoffice;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * 转换排队计数
 * <p>
 * 计数的是「已受理但还没结束」的任务：正在转换的 + 等待槽位的。
 * 上限 = {@code maxConcurrency + queueCapacity}，超过就直接拒绝，避免请求无限堆在客户端里
 * 一直等到超时。
 * <p>
 * {@code queueCapacity < 0} 表示不限制（默认），此时 {@link #tryEnter()} 永远成功。
 *
 * @author 张福兴
 * @version 1.0
 * @date 2026/12/11
 * @email zhangfuxing1010@163.com
 */
final class ConversionQueue {

	/**
	 * 不限制队列长度
	 */
	static final int UNLIMITED = -1;

	private final int maxConcurrency;

	private final int queueCapacity;

	/**
	 * 允许同时在途的任务数，-1 表示不限制
	 */
	private final int limit;

	private final AtomicInteger pending = new AtomicInteger();

	ConversionQueue(int maxConcurrency, int queueCapacity) {
		this.maxConcurrency = maxConcurrency;
		this.queueCapacity = queueCapacity;
		this.limit = queueCapacity < 0 ? UNLIMITED : maxConcurrency + queueCapacity;
	}

	/**
	 * 登记一个任务
	 *
	 * @return true 表示可以继续；false 表示队列已满，调用方应该立即失败
	 */
	boolean tryEnter() {
		int current = pending.incrementAndGet();
		if (limit != UNLIMITED && current > limit) {
			pending.decrementAndGet();
			return false;
		}
		return true;
	}

	/**
	 * 任务结束，释放一个位置
	 */
	void exit() {
		pending.decrementAndGet();
	}

	/**
	 * 当前在途任务数
	 */
	int pending() {
		return pending.get();
	}

	/**
	 * 在途任务上限，-1 表示不限制
	 */
	int limit() {
		return limit;
	}

	int getMaxConcurrency() {
		return maxConcurrency;
	}

	int getQueueCapacity() {
		return queueCapacity;
	}
}
