package com.github.zhangfuxing.office.libreoffice;

import java.time.Duration;

/**
 * 转换进度事件
 * <p>
 * LibreOffice 的 {@code --convert-to} 命令行没有百分比输出，转换期间只有进程在跑、没有任何声音，
 * 所以这里能给出的是「阶段 + 心跳」：
 * <ul>
 *     <li>{@link Stage#QUEUED}：任务已受理，等转换槽位（并发满了会停在这一步）</li>
 *     <li>{@link Stage#PREPARING}：拿到槽位，正在把输入写到临时文件</li>
 *     <li>{@link Stage#CONVERTING}：soffice 进程已启动，之后每秒一次心跳，带已耗时</li>
 *     <li>{@link Stage#COMPLETED}：转换完成，输出文件已就绪</li>
 *     <li>{@link Stage#FAILED}：失败，{@link #getError()} 里有原因</li>
 * </ul>
 * 事件对象不可变，回调可能在多个线程上并发触发（{@code maxConcurrency > 1} 时）。
 *
 * @author 张福兴
 * @version 1.0
 * @date 2026/12/11
 * @email zhangfuxing1010@163.com
 */
public final class LibreOfficeProgressEvent {

	/**
	 * 转换阶段
	 */
	public enum Stage {

		/**
		 * 已受理，等待转换槽位
		 */
		QUEUED("已受理，等待转换槽位"),

		/**
		 * 正在准备输入文件
		 */
		PREPARING("准备输入文件"),

		/**
		 * 转换中，每秒一次心跳
		 */
		CONVERTING("转换中"),

		/**
		 * 转换完成
		 */
		COMPLETED("转换完成"),

		/**
		 * 转换失败
		 */
		FAILED("转换失败");

		private final String description;

		Stage(String description) {
			this.description = description;
		}

		public String getDescription() {
			return description;
		}
	}

	private final Stage stage;

	private final String fileName;

	private final String targetFormat;

	private final long sourceBytes;

	private final Duration elapsed;

	private final Duration timeout;

	private final Throwable error;

	private final boolean fromCache;

	LibreOfficeProgressEvent(Stage stage, String fileName, String targetFormat, long sourceBytes,
			Duration elapsed, Duration timeout, Throwable error, boolean fromCache) {
		this.stage = stage;
		this.fileName = fileName;
		this.targetFormat = targetFormat;
		this.sourceBytes = sourceBytes;
		this.elapsed = elapsed;
		this.timeout = timeout;
		this.error = error;
		this.fromCache = fromCache;
	}

	/**
	 * 当前阶段
	 */
	public Stage getStage() {
		return stage;
	}

	/**
	 * 源文件名（不含路径），批量转换时用它统计进度
	 */
	public String getFileName() {
		return fileName;
	}

	/**
	 * 目标格式，如 {@code pdf}、{@code docx:MS Word 2007 XML}
	 */
	public String getTargetFormat() {
		return targetFormat;
	}

	/**
	 * 输入文件字节数，未知时为 -1
	 */
	public long getSourceBytes() {
		return sourceBytes;
	}

	/**
	 * 从任务受理到当前事件的耗时
	 */
	public Duration getElapsed() {
		return elapsed;
	}

	/**
	 * 本次转换的超时时间
	 */
	public Duration getTimeout() {
		return timeout;
	}

	/**
	 * 失败原因，仅 {@link Stage#FAILED} 有值
	 */
	public Throwable getError() {
		return error;
	}

	/**
	 * 结果是否来自缓存（未启动 soffice）
	 */
	public boolean isFromCache() {
		return fromCache;
	}

	/**
	 * 是否为终态（完成或失败）
	 */
	public boolean isTerminal() {
		return stage == Stage.COMPLETED || stage == Stage.FAILED;
	}

	/**
	 * 一行文字描述，日志或控制台直接用
	 */
	public String describe() {
		StringBuilder text = new StringBuilder();
		text.append(stage.getDescription()).append(' ').append(fileName);
		if (targetFormat != null && !targetFormat.isBlank()) {
			text.append(" -> ").append(targetFormat);
		}
		if (elapsed != null) {
			text.append("，已耗时 ").append(elapsed.toMillis()).append(" ms");
		}
		if (sourceBytes >= 0) {
			text.append("，输入 ").append(sourceBytes).append(" 字节");
		}
		if (stage == Stage.CONVERTING && timeout != null) {
			text.append("，超时 ").append(timeout.toSeconds()).append(" s");
		}
		if (fromCache) {
			text.append("，命中缓存");
		}
		if (error != null) {
			text.append("，原因：").append(error.getMessage());
		}
		return text.toString();
	}

	@Override
	public String toString() {
		return "LibreOfficeProgressEvent{" + describe() + '}';
	}
}
