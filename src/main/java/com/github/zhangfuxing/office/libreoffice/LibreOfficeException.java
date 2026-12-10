package com.github.zhangfuxing.office.libreoffice;

import java.io.Serial;

/**
 * LibreOffice 操作异常
 *
 * @author 张福兴
 * @version 1.0
 * @date 2026/12/10
 * @email zhangfuxing1010@163.com
 */
public class LibreOfficeException extends RuntimeException {

	@Serial
	private static final long serialVersionUID = 1L;

	public LibreOfficeException(String message) {
		super(message);
	}

	public LibreOfficeException(String message, Throwable cause) {
		super(message, cause);
	}
}
