package com.github.zhangfuxing.office.libreoffice;

import java.io.File;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * LibreOffice 可执行文件查找工具
 * <p>
 * 查找顺序：
 * <ol>
 *     <li>显式传入的路径</li>
 *     <li>系统属性 {@code libreoffice.config.executable}、{@code libreoffice.executable}</li>
 *     <li>环境变量 {@code LIBREOFFICE_HOME}、{@code SOFFICE_PATH}</li>
 *     <li>{@code PATH} 中的 {@code soffice} / {@code libreoffice}</li>
 *     <li>各操作系统的常见安装目录</li>
 * </ol>
 *
 * @author 张福兴
 * @version 1.0
 * @date 2026/12/10
 * @email zhangfuxing1010@163.com
 */
public final class LibreOfficeFinder {

	private static final String[] PROPERTY_KEYS = {
			"libreoffice.config.executable",
			"libreoffice.executable"
	};

	private static final String[] COMMAND_NAMES = {
			"soffice.exe", "soffice", "libreoffice.exe", "libreoffice"
	};

	private LibreOfficeFinder() {
	}

	/**
	 * 自动查找 soffice，找不到时返回空
	 */
	public static Optional<Path> find() {
		return find(null);
	}

	/**
	 * 查找 soffice，优先使用显式传入的路径
	 *
	 * @param configured 显式指定的可执行文件路径，可为 null
	 *
	 * @return 可执行文件路径
	 */
	public static Optional<Path> find(String configured) {
		Path path = usable(configured);
		if (path != null) {
			return Optional.of(path);
		}

		for (String key : PROPERTY_KEYS) {
			path = usable(System.getProperty(key));
			if (path != null) {
				return Optional.of(path);
			}
		}

		path = fromEnvironment();
		if (path != null) {
			return Optional.of(path);
		}

		path = fromPath();
		if (path != null) {
			return Optional.of(path);
		}

		return Optional.ofNullable(fromKnownLocations());
	}

	/**
	 * 判断给定路径是否为可用的 soffice 文件
	 */
	static boolean isExecutable(Path path) {
		return path != null && Files.isRegularFile(path);
	}

	private static Path usable(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		try {
			return usable(Paths.get(value.trim()));
		} catch (InvalidPathException e) {
			return null;
		}
	}

	private static Path usable(Path path) {
		return isExecutable(path) ? path : null;
	}

	private static Path fromEnvironment() {
		String home = System.getenv("LIBREOFFICE_HOME");
		if (home != null && !home.isBlank()) {
			List<Path> candidates = new ArrayList<>();
			try {
				Path root = Paths.get(home.trim());
				candidates.add(root.resolve("program").resolve(executableName()));
				candidates.add(root.resolve(executableName()));
				candidates.add(root);
			} catch (InvalidPathException ignored) {
				// 忽略非法路径，继续查找
			}
			Path found = firstExecutable(candidates);
			if (found != null) {
				return found;
			}
		}

		String sofficePath = System.getenv("SOFFICE_PATH");
		Path path = usable(sofficePath);
		if (path != null) {
			return path;
		}
		return null;
	}

	private static Path fromPath() {
		String pathValue = System.getenv("PATH");
		if (pathValue == null || pathValue.isBlank()) {
			return null;
		}
		for (String directory : pathValue.split(File.pathSeparator)) {
			if (directory.isBlank()) {
				continue;
			}
			for (String name : COMMAND_NAMES) {
				try {
					Path candidate = Paths.get(directory.trim(), name);
					if (isExecutable(candidate)) {
						return candidate;
					}
				} catch (InvalidPathException ignored) {
					// 忽略非法路径，继续查找
				}
			}
		}
		return null;
	}

	private static Path fromKnownLocations() {
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		if (os.contains("win")) {
			return fromWindowsLocations();
		}
		if (os.contains("mac")) {
			return usable(Paths.get("/Applications/LibreOffice.app/Contents/MacOS/soffice"));
		}
		return fromUnixLocations();
	}

	private static Path fromWindowsLocations() {
		List<Path> candidates = new ArrayList<>();
		addWindowsCandidate(candidates, System.getenv("ProgramFiles"), "LibreOffice", "program", "soffice.exe");
		addWindowsCandidate(candidates, System.getenv("ProgramW6432"), "LibreOffice", "program", "soffice.exe");
		addWindowsCandidate(candidates, System.getenv("ProgramFiles(x86)"), "LibreOffice", "program", "soffice.exe");
		addWindowsCandidate(candidates, System.getenv("LOCALAPPDATA"), "Programs", "LibreOffice", "program", "soffice.exe");
		candidates.add(Paths.get("C:\\Program Files\\LibreOffice\\program\\soffice.exe"));
		candidates.add(Paths.get("C:\\Program Files (x86)\\LibreOffice\\program\\soffice.exe"));
		return firstExecutable(candidates);
	}

	private static void addWindowsCandidate(List<Path> candidates, String base, String... parts) {
		if (base == null || base.isBlank()) {
			return;
		}
		try {
			Path path = Paths.get(base.trim());
			for (String part : parts) {
				path = path.resolve(part);
			}
			candidates.add(path);
		} catch (InvalidPathException ignored) {
			// 忽略非法路径
		}
	}

	private static Path fromUnixLocations() {
		List<Path> candidates = new ArrayList<>();
		candidates.add(Paths.get("/usr/bin/soffice"));
		candidates.add(Paths.get("/usr/local/bin/soffice"));
		candidates.add(Paths.get("/snap/bin/libreoffice"));
		candidates.add(Paths.get("/usr/lib/libreoffice/program/soffice"));
		candidates.add(Paths.get("/opt/libreoffice/program/soffice"));
		Path found = firstExecutable(candidates);
		if (found != null) {
			return found;
		}

		// /opt/libreoffice7.6/program/soffice 这类带版本号的安装目录
		String[] optRoots = {"/opt", "/usr/lib"};
		for (String root : optRoots) {
			try (DirectoryStream<Path> stream = Files.newDirectoryStream(Paths.get(root), "libreoffice*")) {
				for (Path directory : stream) {
					Path candidate = directory.resolve("program").resolve("soffice");
					if (isExecutable(candidate)) {
						return candidate;
					}
				}
			} catch (IOException ignored) {
				// 目录不存在或无权限，跳过
			}
		}
		return null;
	}

	private static Path firstExecutable(List<Path> candidates) {
		for (Path candidate : candidates) {
			if (isExecutable(candidate)) {
				return candidate;
			}
		}
		return null;
	}

	private static String executableName() {
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		return os.contains("win") ? "soffice.exe" : "soffice";
	}
}
