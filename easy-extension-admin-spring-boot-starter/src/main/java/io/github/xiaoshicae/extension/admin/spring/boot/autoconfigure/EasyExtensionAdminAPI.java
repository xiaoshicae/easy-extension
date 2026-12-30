package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure;

import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.model.AbilityInfo;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.model.BusinessInfo;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.model.ConfigInfo;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.model.DefaultImplInfo;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.model.ExtensionPointInfo;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.model.MatcherParamInfo;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.model.Response;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.properties.Consts;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.service.ExtensionInfoService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST API controller for the easy-extension admin UI.
 */
@RestController
// the configured path without trailing slashes, like EasyExtensionAdminConfigurationProperties.getPath()
@RequestMapping("#{'${easy-extension.admin.path:" + Consts.DEFAULT_ROOT_PATH + "}'.replaceAll('(?<=.)/+$', '')}" + Consts.API_URL_SUFFIX)
public class EasyExtensionAdminAPI {
    private final ExtensionInfoService extensionInfoService;

    public EasyExtensionAdminAPI(ExtensionInfoService extensionInfoService) {
        this.extensionInfoService = extensionInfoService;
    }

    @GetMapping("/config-info")
    public Response<ConfigInfo> getConfigInfo() {
        return Response.OK(extensionInfoService.getConfigInfo());
    }

    @GetMapping("/matcher-param")
    public Response<MatcherParamInfo> getMatcherParamClassInfo() {
        return Response.OK(extensionInfoService.getMatcherParamInfo());
    }

    @GetMapping("/default-implementation")
    public Response<DefaultImplInfo> getDefaultImplInfo() {
        return Response.OK(extensionInfoService.getDefaultImplInfo());
    }

    /**
     * Get a paginated list of extension points.
     *
     * @param offset starting index (0-based), not negative
     * @param limit  number of items to return (capped at {@value Consts#DEFAULT_MAX_PAGINATION_LIMIT})
     * @return paginated list of extension points
     */
    @GetMapping("/extension-points")
    public Response<List<ExtensionPointInfo>> getExtensionPoints(
            @RequestParam(value = "offset", defaultValue = "0") int offset,
            @RequestParam(value = "limit", defaultValue = "50") int limit) {
        return page(extensionInfoService.getAllExtensionPoints(), offset, limit);
    }

    /**
     * Get a paginated list of abilities.
     *
     * @param offset starting index (0-based), not negative
     * @param limit  number of items to return (capped at {@value Consts#DEFAULT_MAX_PAGINATION_LIMIT})
     * @return paginated list of abilities
     */
    @GetMapping("/abilities")
    public Response<List<AbilityInfo>> getAbilities(
            @RequestParam(value = "offset", defaultValue = "0") int offset,
            @RequestParam(value = "limit", defaultValue = "50") int limit) {
        return page(extensionInfoService.getAllAbilities(), offset, limit);
    }

    /**
     * Get a paginated list of businesses.
     *
     * @param offset starting index (0-based), not negative
     * @param limit  number of items to return (capped at {@value Consts#DEFAULT_MAX_PAGINATION_LIMIT})
     * @return paginated list of businesses
     */
    @GetMapping("/businesses")
    public Response<List<BusinessInfo>> getBusinesses(
            @RequestParam(value = "offset", defaultValue = "0") int offset,
            @RequestParam(value = "limit", defaultValue = "50") int limit) {
        return page(extensionInfoService.getAllBusiness(), offset, limit);
    }

    private static <T> Response<List<T>> page(List<T> all, int offset, int limit) {
        if (offset < 0) {
            throw new IllegalArgumentException("offset should not be negative");
        }
        int cappedLimit = Math.min(Math.max(limit, 1), Consts.DEFAULT_MAX_PAGINATION_LIMIT);
        int from = Math.min(offset, all.size());
        int to = Math.min(from + cappedLimit, all.size());
        return Response.OK(all.subList(from, to), all.size());
    }

    /**
     * Drops the cached class information, so that sources edited while the application runs are read again. The
     * extension points, abilities and businesses themselves are fixed once the extension context is built.
     *
     * @return success response
     */
    @PostMapping("/cache/refresh")
    public Response<Void> refreshCache() {
        extensionInfoService.invalidateCache();
        return Response.OK(null);
    }
}
