package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties("easy-extension.admin")
public class EasyExtensionAdminConfigurationProperties {
    /**
     * 是否启用管理后台，默认关闭：后台会展示源码。只有 true 才启用。
     * Whether the admin is on. Off by default, because it shows source code; only true turns it on.
     */
    private Boolean enable = false;

    /**
     * 管理后台访问的path，不能是根路径 /
     * path of admin, must not be the root /
     */
    // a literal, not Consts.DEFAULT_ROOT_PATH: the generated configuration metadata only picks up literals
    private String path = "/easy-extension-admin";

    /**
     * 项目接入文档
     * document of project
     */
    private String docUrl = "";

    /**
     * 允许跨域访问管理后台 API 的源。默认为空，即不允许跨域；后台页面与 API 同源，不需要配置。
     * Origins allowed to call the admin API from another site (CORS). Empty by default: none; the admin UI itself needs none.
     */
    private List<String> allowedOrigins = List.of();

    /**
     * 扩展点在管理后台的展示顺序，使用类的简单名称（SimpleName）。
     * 未列出的扩展点按注册顺序排在末尾。
     * <p>
     * Display order of extension points in the admin UI, using class simple names.
     * Unlisted extension points are appended at the end in their registration order.
     * </p>
     */
    private List<String> extensionPointOrder = List.of();

    /**
     * 认证配置。留空则不启用任何内置认证；应用仍可自行提供
     * {@code AdminAuthenticationProvider} bean 以接入 Spring Security 等。
     * Authentication config; leave empty to ship no built-in auth. Applications
     * may still register their own {@code AdminAuthenticationProvider} beans
     * (e.g. delegating to Spring Security).
     */
    private Auth auth = new Auth();

    public Boolean getEnable() {
        return enable;
    }

    public void setEnable(Boolean enable) {
        this.enable = enable;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        if (path == null || path.isBlank()) {
            throw new IllegalArgumentException("Admin path must not be null or blank");
        }
        // "ops", "/ops" and "/ops/" are the same path; EasyExtensionAdminAPI does this for its mapping, too
        String normalized = (path.startsWith("/") ? path : "/" + path).replaceAll("(?<=.)/+$", "");
        if (normalized.equals("/")) {
            throw new IllegalArgumentException("Admin path must not be the root of the application, use e.g. /easy-extension-admin");
        }
        this.path = normalized;
    }

    public String getDocUrl() {
        return docUrl;
    }

    public void setDocUrl(String docUrl) {
        this.docUrl = docUrl;
    }

    public List<String> getAllowedOrigins() {
        return allowedOrigins;
    }

    public void setAllowedOrigins(List<String> allowedOrigins) {
        this.allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
    }

    public List<String> getExtensionPointOrder() {
        return extensionPointOrder;
    }

    public void setExtensionPointOrder(List<String> extensionPointOrder) {
        this.extensionPointOrder = extensionPointOrder;
    }

    public Auth getAuth() {
        return auth;
    }

    public void setAuth(Auth auth) {
        this.auth = auth == null ? new Auth() : auth;
    }

    public static class Auth {
        /**
         * HTTP Basic 认证配置。配置了用户名或密码即启用，两者必须同时配置，
         * 否则启动失败；都留空则禁用。
         */
        private Basic basic = new Basic();

        public Basic getBasic() {
            return basic;
        }

        public void setBasic(Basic basic) {
            this.basic = basic == null ? new Basic() : basic;
        }
    }

    public static class Basic {
        /** 用户名，须与密码同时配置；两者都留空则禁用内置 Basic 认证。 */
        private String username = "";
        /** 密码，须与用户名同时配置；支持占位符 {@code ${...}}，建议从环境变量注入。 */
        private String password = "";
        /** WWW-Authenticate 中的 realm。 */
        private String realm = "Easy Extension Admin";

        public String getUsername() {
            return username;
        }

        public void setUsername(String username) {
            this.username = username == null ? "" : username;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password == null ? "" : password;
        }

        public String getRealm() {
            return realm;
        }

        public void setRealm(String realm) {
            this.realm = realm;
        }
    }
}
