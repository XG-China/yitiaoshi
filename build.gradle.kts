plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

/**
 * Windows 上工程路径含中文时，Gradle 的测试 worker 无法从非 ASCII 路径加载 class
 * （表现为 ClassNotFoundException），AGP 也会直接拒绝构建。
 * 这里把构建产物重定向到 ASCII 临时目录，源码和工程结构保持不变。
 */
if (rootDir.absolutePath.any { it.code > 127 }) {
    val safeRoot = File(System.getProperty("java.io.tmpdir"), "yitiaoshi-build")
    allprojects {
        layout.buildDirectory.set(File(safeRoot, name))
    }
}
