package com.github.zhangfuxing.office.libreoffice;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.multipdf.PDFMergerUtility;

/**
 * PDF 合并的 PDFBox 封装
 * <p>
 * PDFBox 是可选依赖，单独放在这个类里，保证 {@link MergeableLibreOfficeClient}
 * 在没引入 PDFBox 时仍能被加载，只有真正调用合并方法才会因缺类失败。
 *
 * @author 张福兴
 * @version 1.0
 * @date 2026/12/10
 * @email zhangfuxing1010@163.com
 */
final class PdfMergeSupport {

	private PdfMergeSupport() {
	}

	/**
	 * 按顺序把多个 PDF 合并成一个
	 * <p>
	 * 先写临时文件再原子替换，避免合并中途失败把目标文件写坏。
	 * 使用临时文件方式的流缓存，大文件走磁盘缓冲，不整块堆内存。
	 *
	 * @param pdfFiles 待合并的 PDF，顺序即结果页序
	 * @param target   目标文件
	 */
	static void merge(List<Path> pdfFiles, Path target) throws IOException {
		Path absoluteTarget = target.toAbsolutePath();
		Path parent = absoluteTarget.getParent();
		if (parent != null) {
			Files.createDirectories(parent);
		}

		Path temp = Files.createTempFile(parent, ".common-utils-merge-", ".pdf");
		try {
			PDFMergerUtility merger = new PDFMergerUtility();
			merger.setDestinationFileName(temp.toString());
			for (Path pdf : pdfFiles) {
				merger.addSource(pdf.toFile());
			}
			merger.mergeDocuments(IOUtils.createTempFileOnlyStreamCache());

			try {
				Files.move(temp, absoluteTarget, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(temp, absoluteTarget, StandardCopyOption.REPLACE_EXISTING);
			}
		} finally {
			Files.deleteIfExists(temp);
		}
	}
}
