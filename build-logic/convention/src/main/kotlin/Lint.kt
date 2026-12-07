import com.android.build.api.dsl.Lint
import java.io.File

/**
 * Lint runs on every module and fails the build on security findings. The list in config/lint/lint.xml raises the
 * security checks that default to warnings (e.g. TrustAllX509TrustManager, SetJavaScriptEnabled) to errors.
 */
fun Lint.configureSecurityLint(config: File) {
    lintConfig = config
    abortOnError = true
    warningsAsErrors = false
    checkDependencies = true
    checkReleaseBuilds = true
    htmlReport = true
    sarifReport = true
}
