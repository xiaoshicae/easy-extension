package io.github.xiaoshicae.extension.admin.webfixture;

import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HostController {
    @ExtensionInject
    private Notice notice;

    /** Uses an extension point, so it fails without a binding. */
    @GetMapping("/")
    String home() {
        notice.send();
        return "home";
    }

    @GetMapping({"/host", "/easy-extension-admin/host"})
    String host() {
        return "host";
    }
}
