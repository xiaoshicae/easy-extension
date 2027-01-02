package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure;

import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.properties.Consts;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.properties.EasyExtensionAdminConfigurationProperties;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.server.RequestPath;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.mvc.AbstractUrlViewController;
import org.springframework.web.util.ServletRequestPathUtils;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;

/**
 * Controller that redirects admin home path to the admin UI index page.
 * <p>
 * Supports dynamic path configuration via {@code easy-extension.admin.path}.
 * </p>
 */
public class EasyExtensionAdminHome extends AbstractUrlViewController {
    private final String rootPath;
    private final String page;

    public EasyExtensionAdminHome(EasyExtensionAdminConfigurationProperties properties) {
        String path = properties.getPath();
        if (path == null || path.isBlank()) {
            throw new IllegalStateException("Admin path must not be null or blank. Check 'easy-extension.admin.path' configuration.");
        }
        this.rootPath = path;
        this.page = rootPath + Consts.ADMIN_UI_RESOURCE_HOME_PATH;
    }

    public String getRootPath() {
        return rootPath;
    }

    /**
     * Redirects with an address that is relative to the requested one, which is right whatever comes before the admin path:
     * a context path, a servlet path, or a prefix that only a proxy knows. Without a view, because an application with a
     * Spring MVC configuration of its own may not resolve it.
     */
    @Override
    protected ModelAndView handleRequestInternal(HttpServletRequest request, HttpServletResponse response) {
        if (!("redirect:" + page).equals(getViewNameForRequest(request))) {
            return super.handleRequestInternal(request, response); // a subclass leads somewhere else
        }
        response.setStatus(HttpServletResponse.SC_FOUND);
        response.setHeader("Location", pageSeenFrom(request));
        return null;
    }

    private String pageSeenFrom(HttpServletRequest request) {
        // what the browser asked for, also if the application forwards another path to this one
        Object forwarded = request.getAttribute(RequestDispatcher.FORWARD_REQUEST_URI);
        String requested = forwarded != null ? forwarded.toString() : request.getRequestURI();
        if (forwarded == null && requested.endsWith("/")) {
            return Consts.ADMIN_UI_RESOURCE_HOME_PATH.substring(1); // below it, also if a proxy has another name for the admin path
        }
        RequestPath path = ServletRequestPathUtils.parse(request);
        String application = path.value().substring(0, path.value().length() - path.pathWithinApplication().value().length());
        String target = UriUtils.encodePath(page.substring(1), StandardCharsets.UTF_8);
        if (requested.startsWith(application + "/")) {
            requested = requested.substring(application.length()); // the browser may know this part under another name
        } else {
            target = application.substring(1) + "/" + target; // another servlet forwards to the one of Spring MVC
        }
        int parents = StringUtils.countOccurrencesOf(requested, "/") - 1;
        // never without a dot: what is in front of a colon in the first part would be taken for a scheme
        return (parents == 0 ? "./" : "../".repeat(parents)) + target;
    }

    /** What {@link AbstractUrlViewController} would redirect to. */
    @Override
    protected String getViewNameForRequest(HttpServletRequest request) {
        return "redirect:" + page;
    }
}
