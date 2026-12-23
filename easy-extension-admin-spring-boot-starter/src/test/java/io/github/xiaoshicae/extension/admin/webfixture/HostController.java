package io.github.xiaoshicae.extension.admin.webfixture;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HostController {
    @GetMapping({"/host", "/easy-extension-admin/host"})
    String host() {
        return "host";
    }
}
