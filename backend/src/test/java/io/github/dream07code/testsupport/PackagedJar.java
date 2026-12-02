package io.github.dream07code.testsupport;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

/**
 * 定位 spring-boot 重打包后的可执行 jar。
 *
 * <p>文件名里带工程版本号，测试不该把它写死——否则每次改版本都要回来改若干个 IT。
 * 这里按「名字前缀 + 最新的修改时间」挑选，兼容 target 下残留的旧版本与
 * spring-boot:repackage 生成的 {@code *.jar.original}。
 */
public final class PackagedJar {

    private static final String PREFIX = "innovation-space-backend";

    private PackagedJar() {
    }

    public static Path path() {
        var target = Path.of("target");
        if (!Files.isDirectory(target)) {
            throw new IllegalStateException("target 目录不存在：IT 需要先打包（mvn verify 会自动执行 package）");
        }
        try (var files = Files.list(target)) {
            return files
                    .filter(Files::isRegularFile)
                    .filter(file -> file.getFileName().toString().startsWith(PREFIX))
                    .filter(file -> file.getFileName().toString().endsWith(".jar"))
                    .max(Comparator.comparingLong(file -> file.toFile().lastModified()))
                    .orElseThrow(() -> new IllegalStateException(
                            "target 下没有可执行 jar，请先执行 mvn package"));
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }
}
