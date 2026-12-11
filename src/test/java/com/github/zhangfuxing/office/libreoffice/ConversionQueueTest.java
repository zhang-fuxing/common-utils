package com.github.zhangfuxing.office.libreoffice;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link ConversionQueue} 单元测试
 *
 * @author 张福兴
 * @date 2026/12/11
 */
public class ConversionQueueTest {

	@Test
	public void testUnlimited() {
		ConversionQueue queue = new ConversionQueue(2, ConversionQueue.UNLIMITED);
		assertEquals(-1, queue.limit());
		for (int i = 0; i < 1000; i++) {
			assertTrue(queue.tryEnter(), "不限制时第 " + (i + 1) + " 个任务不应被拒绝");
		}
		assertEquals(1000, queue.pending());
	}

	@Test
	public void testBounded() {
		ConversionQueue queue = new ConversionQueue(2, 1);
		assertEquals(3, queue.limit());

		assertTrue(queue.tryEnter());
		assertTrue(queue.tryEnter());
		assertTrue(queue.tryEnter());
		assertFalse(queue.tryEnter(), "超过 并发 + 队列 后应拒绝");
		assertEquals(3, queue.pending(), "拒绝的任务不能占用计数");

		queue.exit();
		assertEquals(2, queue.pending());
		assertTrue(queue.tryEnter(), "释放后应重新可用");
	}

	@Test
	public void testNoQueue() {
		ConversionQueue queue = new ConversionQueue(1, 0);
		assertEquals(1, queue.limit());

		assertTrue(queue.tryEnter());
		assertFalse(queue.tryEnter(), "queueCapacity=0 时不允许排队");
	}
}
