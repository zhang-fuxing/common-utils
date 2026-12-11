package com.github.zhangfuxing.office.libreoffice;

import java.io.PrintStream;
import java.util.Objects;

/**
 * 转换进度回调
 * <p>
 * LibreOffice 命令行转换没有百分比可读，这个回调给的是「阶段 + 每秒心跳」，
 * 用来解决“点下按钮后界面完全没反应、不知道是在跑还是卡死”的问题。
 * <p>
 * 最简用法：
 * <pre>{@code
 * LibreOfficeClient client = LibreOfficeClient.builder()
 *         .progressListener(event -> {
 *             if (event.getStage() == LibreOfficeProgressEvent.Stage.CONVERTING) {
 *                 log.info("转换中 {} 已耗时 {} ms", event.getFileName(), event.getElapsed().toMillis());
 *             }
 *         })
 *         .build();
 * }</pre>
 * 想直接在控制台看，用现成的：
 * <pre>{@code
 * LibreOfficeClient client = LibreOfficeClient.builder()
 *         .progressListener(LibreOfficeProgressListener.console())
 *         .build();
 * }</pre>
 * 说明：
 * <ul>
 *     <li>心跳每秒一次，从 soffice 进程启动开始；耗时包含进程启动和退出后的输出落盘等待</li>
 *     <li>回调异常会被吞掉，不会影响转换本身</li>
 *     <li>{@code maxConcurrency > 1} 时回调可能并发触发，需要自己保证线程安全</li>
 *     <li>批量转换时按 {@link LibreOfficeProgressEvent#getFileName()} 计数，即可得到“第几个/共几个”</li>
 * </ul>
 *
 * @author 张福兴
 * @version 1.0
 * @date 2026/12/11
 * @email zhangfuxing1010@163.com
 */
@FunctionalInterface
public interface LibreOfficeProgressListener {

	/**
	 * 收到进度事件
	 *
	 * @param event 进度事件
	 */
	void onProgress(LibreOfficeProgressEvent event);

	/**
	 * 输出到标准输出的监听器，命令行程序直接用
	 */
	static LibreOfficeProgressListener console() {
		return console(System.out);
	}

	/**
	 * 输出到指定流的监听器
	 * <p>
	 * 转换中用单行覆盖刷新，完成或失败时换行。
	 *
	 * @param out 输出流，通常传 {@code System.out}
	 */
	static LibreOfficeProgressListener console(PrintStream out) {
		Objects.requireNonNull(out, "out 不能为 null");
		return new LibreOfficeProgressListener() {

			private boolean inline;

			@Override
			public synchronized void onProgress(LibreOfficeProgressEvent event) {
				String line = "[libreoffice] " + event.describe();
				if (event.getStage() == LibreOfficeProgressEvent.Stage.CONVERTING) {
					out.print('\r');
					out.print(line);
					out.flush();
					inline = true;
					return;
				}
				if (inline) {
					out.print('\r');
					out.print(" ".repeat(100));
					out.print('\r');
					inline = false;
				}
				out.println(line);
			}
		};
	}
}
