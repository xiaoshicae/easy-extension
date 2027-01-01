package io.github.xiaoshicae.extension.spring.boot.scanfixture;

import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionScan;
import org.springframework.context.annotation.Configuration;

/** The packages to scan are a property of the application. */
@Configuration
@ExtensionScan(basePackages = "${modules}")
public class ConfiguredPackages {
}
