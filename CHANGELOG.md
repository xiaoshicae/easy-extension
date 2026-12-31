# Changelog

## 5.2.0 (2026-12-31)

**Before upgrading:**
- The admin is off by default, and its beans do not exist then. Set `easy-extension.admin.enable=true` where it is used. Without it, application code that injects `ExtensionInfoService`, `EasyExtensionAdminConfigurationProperties` or another bean of the admin fails the startup, unless it injects an `ObjectProvider` of it.
- In strict mode, static resources are served even if no business matches. Strict mode is no access control: files that not everybody may read need protection of their own, even if a request without a business could not reach them until now.

### Changed
- Admin: `easy-extension.admin.enable` defaults to `false`, and only `true` turns the admin on. The dependency is part of the application in every environment and the admin shows source code, so a missing property must not expose it. As long as the property is missing or has another value (`yes`, `1`), one `INFO` line at startup says how to turn the admin on. While the admin is off, its paths are bound like all others.
- Admin: the UI files moved out of `META-INF/resources/webjars`, where Spring Boot served them at `/webjars/easy-extension-admin-ui/...` even with the admin turned off. The address below `easy-extension.admin.path` is unchanged.
- Admin: `easy-extension.admin.path=/` fails the startup of an application that turns the admin on. Neither the UI nor the API worked there, and the admin took over `/` of the application.
- Starter: a `WARN` at startup if the `MatcherParamResolver` bean returns a type that one of the businesses can never match on (`MatcherParamResolver<Long>` next to `Matcher<String>`). No request can be bound then: each fails with a `ClassCastException`, which does not name the cause.
- Starter: the error for `@ExtensionInject` on a field of an unsupported type (`Set<X>`, ...) names the alternatives.
- Starter: the packages are scanned before the `BeanDefinitionRegistryPostProcessor`s that have no order, no longer among them (`ExtensionScannerConfigurer` is `Ordered`). This only matters to a processor that registers a bean under the name of a scanned class to replace it: use a `@Bean` method for that.
- Core: if an implementation calls the extension point it implements through the injected `X`, the resulting `StackOverflowError` has a message that says so and how to build on another implementation. The original error is its cause.

### Deprecated
- Starter: `@ExtensionInject` on a parameter that is neither an extension point nor a `List` of one (`Set<X>`, `X[]`, a class). The annotation is ignored there and Spring injects the beans of the type, whatever the business is. This is logged as a `WARN` now, and will fail the startup in 6.0, as it does for fields. `Optional<X>` and `ObjectProvider<X>` parameters stay supported.

### Fixed
- Starter: static resources, unknown addresses (404) and view controllers that only forward or redirect answered 500 in strict mode if no business matched. No controller of the application runs for them, so they are now answered without a binding. If a business matches, the request is bound as before; an exception of the `MatcherParamResolver` and several matching businesses are still errors. Interceptors of the application that run for such requests cannot rely on a binding: an extension point they call without one fails with `NO_BINDING`.
- Starter: `@Ability`, `@Business` and `@DefaultImplementation` classes in a scope with a proxy (`@RefreshScope` of Spring Cloud, `@RequestScope`, ...) failed the startup with a `ClassCastException`. Every call now reaches the current instance of the scope, and a refresh of Spring Cloud waits for the calls that are running, as it does for other beans. A `@Bean` method with `@DefaultImplementation` and such a scope did start, but the instance created at startup answered forever.
- Starter: a `@Business` or `@Ability` class that Spring itself subclasses, e.g. because it has a `@Lookup` method, failed the startup.
- Starter: the filter that drops leftover bindings (`easy-extension.enable-session-auto-cleanup`) also runs for async dispatches, which end on a thread of their own.
- Admin: comments were shown with their closing `*/` when it is on the last line of the text, as in `/** Freight. */`.
- Starter: a CORS preflight request answered 500 in strict mode when the business is identified by a request header, so browsers blocked the actual request. A preflight only announces the headers, it carries no values. `ExtensionSessionInterceptor` no longer binds preflight requests, also not in non-strict mode; the actual request is bound as before. Interceptors of the application that run for a preflight cannot rely on a binding.
- Core: methods an extension point inherits from a package-private interface failed with an `UndeclaredThrowableException` (`IllegalAccessException`) when called through the proxy, or through the automatic no-op default.
- Admin: `easy-extension.admin.path` with a trailing slash (`/ops/`) broke the UI and the API; without a leading slash (`ops`), `/ops/` redirected to a wrong address. `EasyExtensionAdminConfigurationProperties.getPath()` now returns the path with a leading and without a trailing slash.
- Admin: the scheme of the `Authorization` header is matched case-insensitively (`basic ...`) by the built-in Basic authentication.

## 5.1.0 (2026-12-24)

### Security
- Admin: HTTP Basic (and any `AdminAuthenticationProvider`) could be bypassed. The check compared the raw request URI with the admin path, so it never applied under a `server.servlet.context-path` or `spring.mvc.servlet.path`, and spellings such as `/easy-extension-admin;x=1/...` got around it; the API returns source code. Authentication now depends on the controller that answers, not on the path. **Upgrade if the admin module is reachable by anyone who should not read the sources**, all versions with `easy-extension.admin.auth` are affected.
- Admin: as a consequence, only the admin API itself is authenticated. Controllers of the application below `{admin.path}/easy-extension-api/`, which the old path check happened to cover, need their own protection. Providers now run inside Spring MVC, after all servlet filters.
- Admin: the API, which returns source code, allowed cross-origin requests from every site. `easy-extension.admin.allowed-origins` is now empty by default: the admin adds no CORS mapping of its own (mappings of the application still apply). The admin UI is not affected. Set it if another site has to call the API.
- Admin: configuring only a username (or only a password) fails the startup. Before, a username without a password accepted the empty password.

### Fixed
- Starter: `@Profile` and `@Conditional...` on abilities, businesses and default implementations ignored the configuration of the application (command line arguments, `application.yml`, ...) and only saw system properties and environment variables. **Check such classes when upgrading**: some that were wrongly missing or wrongly active now follow the configuration, and a business that mounts an ability which is now absent fails the startup. The same goes for conditions on `@ExtensionPoint` interfaces and for placeholders in `@ExtensionScan`.
- Starter: `@ExtensionInject` on a constructor or method parameter whose extension point was not scanned fails the startup, as on a field. Before, Spring injected some implementation, or all of them for a `List`, regardless of the business. This includes optional injection points (`required = false`, `@Nullable`).
- Admin next to a `MatcherParamResolver` in strict mode: the admin UI and API answered 500 because no business matched. The starter no longer binds the admin paths.
- Admin no longer answers `/favicon.ico` of the host application.
- Admin: blank `easy-extension.admin.auth.basic.username` and `password` disable Basic authentication, as documented, instead of failing the startup.
- Admin API: an invalid `offset` / `limit` is a 400 instead of a 500.
- Admin: sources with records, text blocks and other Java 12-21 syntax are shown; so are nested and non-public classes, and default implementations of methods with generic parameters.
- Admin UI: lists of more than 50 entries were cut off without notice; error messages of the API are shown; searching `code:` / `fullName:` accepts values with a colon, and `fullName:` works for businesses; background images are no longer loaded from a third-party CDN.
- Core: extension point `B extends A` with a default implementation each no longer fails with "more than one default implementation": the default written for `A` answers for `A`. Two defaults that both only inherit `A` are still an error.
- Starter: two `@Ability` / `@Business` / `@DefaultImplementation` classes with the same simple name in different packages no longer fail the startup; the second one gets its full class name as bean name.
- Starter: the error-level deprecation of `easy-extension.business-match-order`, announced for 5.0.0, is now really part of the configuration metadata.
- Annotation processor: entries of deleted classes, or of classes that lost their annotation, leave `metadata.json`; the file has no timestamp any more, so builds are reproducible; no warning on JDKs newer than 21.

### Changed
- Core: `null` arguments while assembling a context are always a `RegistrationException` (some were a `NullPointerException` or an `IllegalArgumentException`), and a blank ability code in `MountInfo.ability` / `BusinessDefinition.ability` is rejected instead of meaning the business itself.
- Core: with `BusinessDefinition` / `AbilityDefinition` the matcher param type is derived from the matcher, not from the implementation. Matchers of different types are now detected and **fail the startup**; if one request type serves them all (e.g. it implements both interfaces), set `matcherParamType(...)` / `easy-extension.matcher-param-type`.
- Admin: `ExtensionInfoService` returns unmodifiable lists.
- Admin: `metadata.json` is read with Jackson 3 (`tools.jackson.core:jackson-databind`, which `spring-boot-starter-web` brings anyway); an application that excludes it cannot run the admin module.
- Admin: the bean `adminAuthenticationFilterRegistration` is replaced by `easyExtensionAdminAuthenticationInterceptor`; the module no longer depends on `webjars-locator-lite`: an application that relied on it transitively for version-less `/webjars/...` URLs has to declare it.
- Core: the message of `NO_BUSINESS_MATCHED` says whether the matcher param was `null`, how many businesses are registered and what to do; the registered codes are logged at DEBUG. It still starts with `no business matched`; match on `reason()`, not on the text.
- Core: a mounted ability that can never be the first choice for an extension point, because the business implements it too and does not list `Self`, is a warning at startup. The resolution order is unchanged; list `Self` explicitly to end the warning.
- Admin: a warning at startup if there is no `AdminAuthenticationProvider`, i.e. the admin has no authentication of its own.
- Docs: the quick start begins with a business code and one business; abilities come after it.

### Deprecated
- For removal in 6.0 (compiler warnings): `AdminAuthenticationFilter`, `EasyExtensionAdminAutoConfiguration.adminAuthenticationFilterRegistration`, `ExtensionInfoService.onContextRefreshed`, `ClassUtils.resolveClassWithAnn` / `getClass` / `getClassComment`, `Response.Fail`, `Consts.ADMIN_HOME_PATH` (use `DEFAULT_ROOT_PATH`), `ExtensionPointBeanNameGenerator.genInjectBeanName`.

## 5.0.0 (2026-10-10)

**BREAKING CHANGE:** businesses are identified by their own `match` only. `BusinessResolver`, `BusinessSelector` and `easy-extension.business-match-order` are removed, and several matching businesses is an error in every mode. See [doc/migration-5.0.md](doc/migration-5.0.md).

### Removed
- `core.spi`: `BusinessResolver`, `BusinessSelector`, `OrderedCodeBusinessSelector`; `ExtensionContextBuilder.businessResolver(...)` / `businessSelector(...)`.
- Starter: `easy-extension.business-match-order` (kept in the configuration metadata as an error-level deprecation for tools that read it; Spring Boot otherwise ignores the leftover property); with it `EasyExtensionConfigurationProperties.getBusinessMatchOrder()` / `setBusinessMatchOrder(...)`. The `BusinessResolver` / `BusinessSelector` beans are no longer picked up: `DeferredExtensionContext` takes `(beanFactory, properties)` and the `EasyExtensionAutoConfiguration.extensionContext(...)` bean method takes `(ListableBeanFactory, EasyExtensionConfigurationProperties)`.
- `ResolutionException.Reason.BUSINESS_NOT_FOUND`: a code without a business is now "no business matched". The ordinal of `EXTENSION_NOT_FOUND` moves from 4 to 3; match on the constant or `name()`, not on `ordinal()`.

### Changed
- Several matching businesses fails with `MULTIPLE_BUSINESSES_MATCHED` also when `allow-unknown-business=true` (not strict). Not strict now only means: a request no business matches is answered by the default implementations.
- Every business must implement `Matcher` (`BusinessDefinition.of` with a `null` matcher fails the build), and business matchers always take part in deriving the matcher param type.
- Selecting the business asks every business matcher exactly once per request, also when several match (the list of matching codes is built only for the error message).

## 4.1.1 (2026-10-09)

### Fixed
- Admin UI: the extension point links on the business and ability pages opened `.../latest/extension-points?keyword=...`, which the server answers with 404. The UI uses hash routing, so the links now go to `.../latest/index.html#/extension-points?keyword=...`. Broken since the switch to hash routing in 3.0.1.

### Changed
- Build: the parent POM no longer declares the obsolete OSSRH `distributionManagement` (oss.sonatype.org); publishing goes through the Sonatype Central Portal. No effect on consumers.

## 4.1.0 (2026-10-09)

### Added
- `ExtensionContext.runWith` / `callWith` (for a param or an existing `Resolution`): bind, run and unbind in one call, for any entry point (RPC, messages, jobs, tests).
- `ExtensionContext.isBound()`, `wrap(Runnable)` and `executor(Executor)`: hand the binding of the calling thread over to the thread that runs a task.
- Starter: `ExtensionTaskDecorator`, and `easy-extension.async-propagation=true` to apply it to the task executors Spring Boot configures (`@Async`, `applicationTaskExecutor`); it is combined with the application's own `TaskDecorator` beans.
- Starter: `easy-extension.session-include-path-patterns` (the existing `session-exclude-path-patterns` applies after it).
- HTTP binding is visible: an INFO line at startup says what is bound for which paths (or that nothing binds requests because there is no `MatcherParamResolver` bean), and a DEBUG line per request says what was bound.
- The built-in `Resolution` prints the business and the resolution chain in `toString()`, so `context.current()` can be logged.
- [doc/binding.md](doc/binding.md): how binding works, every entry point, switching threads, troubleshooting.

### Changed
- The `NO_BINDING` message says what to do (bind where the call starts, hand the binding over on other threads, the Spring MVC support of the starter). The old tail `, bind one first: try (Binding b = context.bind(param)) { ... }` is gone: match on `ResolutionException#reason() == NO_BINDING`, not on the text.
- Servlet applications log one more INFO line at startup. Without a `MatcherParamResolver` bean they also get a small bean (`extensionHttpBindingHint`) that only logs that requests are not bound.

### Fixed
- Admin UI: the bundle embedded in `easy-extension-admin-spring-boot-starter` is rebuilt from the current frontend sources. 4.0.0 shipped the pre-4.0 bundle, so the business conflict table still said "priority" instead of the `abilities` order. The English locale also had an unescaped apostrophe that broke the frontend build.

### Compatibility notes
- Binary compatible with 4.0.0. The new `ExtensionContext` methods are `default` methods.
- Source: a class or interface that implements/extends `ExtensionContext<Resolution>` (an unusual type argument) no longer compiles, because `runWith`/`callWith` become ambiguous; override `runWith(Resolution, Runnable)` and `callWith(Resolution, Supplier)`. Any implementation that already declares a method with one of the new names but another return type fails the same way.
- Mockito mocks of `ExtensionContext` also stub the new defaults: `runWith` does not run the body, `callWith`/`wrap`/`executor` return `null`, `isBound` is `false`. Tests that use them should build a real context (`ExtensionContext.builder()`) or use `CALLS_REAL_METHODS`.
- A custom `ExtensionContext` implementation inherits `isBound()`, which relies on `current()` throwing `ResolutionException` with reason `NO_BINDING` when nothing is bound.

## 4.0.0 (2026-10-08)

**BREAKING CHANGE:** 4.0 is a clean redesign and is not source- or binary-compatible with 3.x. See [doc/migration-4.0.md](doc/migration-4.0.md).

### Added
- `ExtensionContext<T>` (immutable, builder based), `Resolution` (immutable snapshot), `Binding` (nestable thread binding).
- `@DefaultImplementation` per extension point; one class may back several points. Extension points whose methods all return `void` get a framework-provided no-op default; a lambda `@Bean` (or `builder.defaultImplementationFor`) can serve as default for a single-method extension point. Hence there is no `optional` flag: every extension point always resolves.
- `@Business(abilities = {...})` with `Self.class`; array order is the priority (`Self.class` marks where the business itself ranks).
- Extension points derived from the full type hierarchy; build-time validation of the whole assembly.
- `BusinessResolver` / `BusinessSelector` SPIs; `ExtensionCatalog` read-only metadata.
- Starter: zero-config scanning, `MatcherParamResolver` + automatic request binding (async aware), `matcher-param-type` property.
- ArchUnit rules keeping core Spring-free and `core.internal` private.

### Fixed (since the first 4.0 draft)
- A business/ability/default that is a JDK dynamic proxy (`spring.aop.proxy-target-class=false`) is accepted.
- `builder.defaultImplementationFor(point, impl)` only covers the given extension point.
- A business may implement no extension point (it only identifies the request and falls through to the defaults).
- Admin `GlobalExceptionHandler` is scoped to the admin API: it used to rewrite the errors of every controller of the host application.
- `Binding.close()` is idempotent from any thread; the container's error dispatch is never bound; `easy-extension.session-exclude-path-patterns` keeps health checks etc. out of strict-mode matching.

### Changed
- `ExtensionContext.proxy/proxyAll` throw `ResolutionException(EXTENSION_NOT_FOUND)` (not `IllegalArgumentException`) for an unregistered extension point.
- `ExtensionProxies` lives in `core.internal`; use `context.proxy(...)` / `context.proxyAll(...)`.
- Starter bean names of the per-extension-point infrastructure beans use the fully qualified interface name; do not refer to them by name.
- `ExtensionContext` is built after all singletons are ready: using `@ExtensionInject` inside abilities/businesses no longer causes a circular dependency.
- All exceptions are unchecked (`RegistrationException`, `ResolutionException`).
- Annotation processor metadata.json is version 2.0 (`abilities`, `DefaultImplementation`).
- Admin reads `ExtensionCatalog`; `priority` is the position in `abilities`; `/default-implementation` returns a list.
- IntelliJ plugin understands `abilities` / `Self`.

### Removed
- `IExtensionContext`, `IExtensionReader`, `IExtensionRegister`, `IAbility`, `IBusiness`, `IProxy`, numeric priorities and the `"code::n"` DSL.
- Named scopes (`initScopedSession`) and runtime (dynamic) registration.
- `@ExtensionPointDefaultImplementation`, `@MatcherParam`, `easy-extension.enable-log` (use the `Resolver` logger at DEBUG).
- Java 17 support: 4.0 needs JDK 21.
