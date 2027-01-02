# Changelog

## 5.3.1 (unreleased)

### Security
- Spring Boot 4.0.11 instead of 4.0.5, with Spring 7.0.12, Tomcat 11.0.30, Jackson 3.1.9 and SLF4J 2.0.20. An application that uses neither `spring-boot-starter-parent` nor the `spring-boot-dependencies` BOM gets the versions of this library, and those of 4.0.5 have known vulnerabilities, some of them critical. Any other application chooses its versions itself.

### Fixed
- Starter: an `@ExtensionInject` parameter of type `Optional<List<X>>` or `ObjectProvider<List<X>>` had the beans of all businesses, whatever the business of the request was, and nothing told the difference. It is an error now, as for any other type that is not supported. So is an `Optional` or `ObjectProvider` of a `Set<X>`, a `Map<String, X>`, an `X[]` or a type that is no extension point. Inject a `List<X>` instead, which is never empty. An `Optional` fails when the bean is created, usually at startup. An `ObjectProvider` only fails once it is used, because Spring does not look for anything before: search for them before upgrading. `Optional<X>` and `ObjectProvider<X>` stay supported, and all of them are still empty if the application does not have the extension point.

## 5.3.0 (2027-01-02)

**Before upgrading:**
- **BREAKING CHANGE: an extension point has to be injected with `@ExtensionInject`.** Otherwise the startup fails, for a single `X` as well as for a `List<X>`, `Set<X>`, `Collection<X>` or `X[]`: with `@Autowired` or `@Resource`, as a plain parameter of a constructor or a `@Bean` method, and in a bean that is autowired by type. Inject it as an `@ExtensionInject X` or `@ExtensionInject List<X>`. What may stay as it is, is listed under Changed.
  - Search for all of them before upgrading. The startup stops at the first one, and a bean that is created later (`@Lazy`, prototype, request scope, a job, a test class) only fails then. If whoever creates such a bean goes on without the extension point, an `ERROR` in the log is the only sign: Spring may take another constructor, and Hibernate creates an entity listener by itself, which is later than the startup if JPA starts in the background.
  - A constructor counts even if Spring would use another one in the end.
  - On a parameter of a test method, `@Autowired` stays next to `@ExtensionInject`.
  - A library that injects extension points without the annotation needs a new version as well.
  - Generated code cannot have the annotation: a MapStruct mapper with an extension point in its `uses` has to become an abstract class with an `@ExtensionInject` field and a method that calls it.
- `@ExtensionInject` on a parameter that is neither an extension point nor a `List` of one (`Set<X>`, `X[]`, a class) fails the startup, too. 5.2.0 logs a `WARN` for each of them and announced this for 6.0.
- `@ExtensionInject X` fails the startup if a method of `X` returns a type that is not public, or declares such a checked exception, even if the method is never called. Make the type public. Such a call ended in an `IllegalAccessError` before, for an exception once it was thrown. As above, a bean that is created later only fails then.
- For an extension point with type parameters, `@ExtensionInject` can inject something else than `@Autowired` did. `@Autowired Price<Order>` was a bean that implements exactly this, whatever the business of the request was. `@ExtensionInject Price<Order>` asks the business of the request, and needs a binding. The type argument is not part of the extension point: if that business implements `Price<Refund>` instead, the call fails with a `ClassCastException`. Where both are needed, use two interfaces that do not extend the same `Price<T>`, as one class cannot implement that twice. An implementation that builds on another one asks for that by its class or with a `@Qualifier`, because the proxy could lead back to the implementation itself.
- If the admin takes its password from a variable, e.g. `password: "${ADMIN_PASSWORD}"`, that variable has to be set wherever the admin is on. The startup fails without it, see Security.
- A `MatcherParamResolver` bean of another auto-configuration, e.g. in a shared library, is always found now. If it was not, the requests were not bound; they are now, and in strict mode an endpoint that needs no business answers with an error. Exclude its path with `easy-extension.session-exclude-path-patterns`.
- Path patterns without a leading slash had no effect and have one now: extension points that are called below an excluded path fail with `NO_BINDING`.
- Two rare cases that used to go unnoticed fail the startup: an `@ExtensionInject` field of type `T` in a generic superclass, where `T` is no extension point in the class of the bean; and with `spring.main.allow-bean-definition-overriding=true`, an extension point without a default implementation whose short name is also the name of a bean. See Fixed.
- References to beans of the admin by name (`@Qualifier`, `@DependsOn`, `getBean`) need the new names, see Changed.
- Behind a proxy that gives the admin another path, e.g. `/shop-admin` for `/easy-extension-admin`, the page opens at the address with a slash at the end (`/shop-admin/`).

### Security
- Admin: the username and the password of the built-in Basic authentication had no effect if they were not known yet when the auto-configuration was evaluated, and **the API, which returns source code, was open**. This concerns credentials that a post-processor loads, e.g. the client of a configuration center, or that come from a `PropertySourcesPlaceholderConfigurer`, and applications that are processed ahead of time by a build that does not know them. The only sign was the warning at startup that the admin has no authentication. They apply now whenever they arrive.
- Admin: Spring Boot keeps a placeholder that has no value as it is. With `username: ops, password: "${ADMIN_PASSWORD}"` and no such variable, the password was the text `${ADMIN_PASSWORD}`, which everybody can guess who knows the documentation. This fails the startup now. A `${` that is meant literally needs a backslash in front of it.
- Admin: an `AdminAuthenticationProvider` that throws an exception is a 401, and the exception is logged. It was a 500 before; the API was not reachable either way.

### Changed
- Errors say what to do about them. The messages got longer at the end, and only the one for a class that is registered twice as the default implementation begins differently. Match on `reason()`, not on the text:
  - `NO_BUSINESS_MATCHED` for a request names its path and how to exclude it if it needs no business (`easy-extension.session-exclude-path-patterns`).
  - `NO_BINDING` mentions the paths that are left out of the binding.
  - `MULTIPLE_BUSINESSES_MATCHED` says to narrow the `match` methods, and to compare a business code the param already carries first.
  - A code that is used twice names both classes, or the one class that uses it twice, e.g. because it is scanned and declared as a bean. So does a second default implementation of an extension point.
  - An ability that is mounted or required but not registered: register it, or add its package to the scan.
- Core: the startup log lists the codes of the businesses. A business in a package that is not scanned is no error, this is where it shows.
- Starter: an async request (`Callable`, `DeferredResult`, ...) keeps the business and the abilities it started with. The async dispatch used to ask the `MatcherParamResolver` and all `match` methods again, and could come to another result, e.g. because the order had been changed in between.
- Starter: an extension point that is injected without `@ExtensionInject` fails the startup. `@Autowired X` was the proxy as well, unless it has type parameters, but `@Autowired List<X>` had the beans of all businesses, whatever the business of the request was, and nothing told the difference. Not affected are:
  - one particular bean: by its class, with a `@Qualifier` or an annotation based on one, by the name or the `type` of a `@Resource`, or with an expression in `@Value`;
  - all beans: as a `Map<String, X>`, or in the order of a `List<X>` with the `orderedStream()` of an `ObjectProvider<X>`;
  - an `Optional<X>` and an `ObjectProvider<X>`, which contain the proxy;
  - a `List<X>` that is a bean itself, if the field or parameter has the name of that bean, and a collection class of the application;
  - the `T` or `List<T>` of a generic superclass, because only the subclass says whether it is an extension point;
  - a constructor parameter of a class that has an `@ExtensionInject` field of the same type, maybe in a superclass, e.g. a constructor of Lombok;
  - an interface with `@ExtensionPoint` outside of the scanned packages.
- Starter: `@ExtensionInject` on a parameter of any other type than `X` and `List<X>` fails the startup, as it does for fields. The annotation was ignored there, and Spring injected the beans of the type, whatever the business was. `Optional<X>` and `ObjectProvider<X>` parameters stay supported.
- Starter: `@ExtensionInject X` on a field or parameter fails the startup if a method of `X` returns a type that is not public, or declares such a checked exception. The error names the types. A call through the injected proxy ended in an `IllegalAccessError`, for an exception only once it was thrown. Nothing else is refused: a `List<X>` has the implementations themselves, and the proxy of an `Optional<X>`, an `ObjectProvider<X>` or `context.proxy(X)` still fails only when such a method is called.
- Starter: an `Optional` or `ObjectProvider` of an extension point with type parameters, e.g. `ObjectProvider<Price<Order>>`, contains the proxy, as for any other extension point. Spring used to prefer a bean that declares exactly this type. With one such business, it answered for all the others; with several, Spring took the one that is `@Primary`, or failed. None of the implementations may be `@Primary` there any more, because the proxy is. In a class that implements the extension point itself it is still the bean that Spring prefers: that class builds on another implementation, and the proxy could lead back to it.
- Starter: a `WARN` at startup in three cases that used to go unnoticed: the application extends `WebMvcConfigurationSupport`, so Spring MVC does not ask for the interceptor that binds the requests; a scanned class is not registered because another bean has its name; and a class with `@Business` or `@Ability` answers for all the others, because it inherits `@DefaultImplementation`, e.g. from an abstract class, and nothing else is the default.
- Starter: `easy-extension.enable-session-auto-cleanup` accepts every spelling of a boolean. `on`, `yes` and `1` used to turn the clean-up off.
- Admin: the JSON of the API does not depend on the settings of the application any more (naming strategy, leaving out empty fields, a `ResponseBodyAdvice` that wraps every answer). The page could not read it then.
- Admin: the beans are named `easyExtensionAdminSourceCodeReader`, `easyExtensionAdminMetadataJsonReader` and `easyExtensionAdminExtensionInfoService`, so that an application may have beans named `sourceCodeReader`, `metadataJsonReader` and `extensionInfoService`. Injection by type is not affected.
- Admin: a `WARN` at startup if the application adds a path prefix to all controllers, because the page does not find its API then. The prefix stays, as the application may protect what is below it; the package `io.github.xiaoshicae.extension.admin` has to be left out of the predicate.
- Annotation processor: the entries of `metadata.json` are sorted by class name, and a class with two of the annotations has one entry, so the file no longer depends on the order in which the sources are compiled.

### Deprecated
- Admin: `EasyExtensionAdminAutoConfiguration.easyExtensionAdminAuthenticationInterceptor(List)` is no longer the method that creates the bean of this name.

### Fixed
- Starter: a business or an ability that extends the default implementation to change one of its methods failed the startup, and so did an ability that extends a business. Spring also finds the annotation of the superclass, so the class was taken for both. Now a class is what its own annotation says. If what it inherits has no other default implementation, either the error names the extension point, or a `WARN` says that the class answers for all the others, see Changed.
- Starter: an application that was processed ahead of time (AOT) did not start, because the packages were scanned a second time. The admin works in such an application, too. Native images were not tested.
- Starter: `@ExtensionInject` on a `final` field wrote the field again after the constructor had set the same value. JDK 26 and later warn about writing final fields, and will refuse it one day. With `@RequiredArgsConstructor` of Lombok, `List<X>` fields also need `lombok.copyableAnnotations += io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject` in `lombok.config`: without it the constructor receives another list, which has to be replaced. Lombok copies the annotation to getters as well, where it is not allowed: such a class cannot have `@Getter`, `@Data` or `@Value`.
- Starter: `@ExtensionInject` had no effect on the parameters of constructors and methods in an application whose Spring Data repositories are created lazily or in the background (`spring.data.jpa.repositories.bootstrap-mode`): a `List<X>` was the beans of all businesses, whatever the business of the request was. The only sign was a `WARN` about the `AutowireCandidateResolver` of Spring Data.
- Starter: an `@ExtensionInject` field stayed `null` in beans that Spring creates early, e.g. an `Advisor`, a `BeanPostProcessor` or what these depend on.
- Starter: an `@ExtensionInject` field in a generic superclass (`T point`, `List<T> points`) failed the startup, although the class of the bean says what `T` is. A field of type `T extends X` was always `X`; it now follows the class of the bean as well, and if `T` is no extension point there, the startup fails.
- Starter: an application deployed as a WAR in strict mode answered a request without a business with the error page of the server and its stack trace instead of its own, and with 500 even for an unknown address (404): no business matched the request for the error page either. As with an embedded server, the error page is not bound any more: one that calls an extension point has to bind by itself, e.g. with `runWith`.
- Starter: a `MatcherParamResolver` bean of another auto-configuration was not always found, depending on the names of the two.
- Starter: a path pattern without a leading slash (`api/**`) in `easy-extension.session-include-path-patterns` or `session-exclude-path-patterns` matched nothing.
- Starter: a placeholder in `@ExtensionScan` may stand for several packages, separated by commas.
- Starter: an extension point whose short name is also the name of a bean failed the startup. With `spring.main.allow-bean-definition-overriding=true`, it was left out without notice. Now it is registered like any other, so it needs a default implementation, and is injected with `@ExtensionInject`.
- Starter: qualifier types that a `CustomAutowireConfigurer` adds were lost.
- Core: `Resolution.explain` gave the default implementation the position of an ability if other abilities had been skipped.
- Core: the explanation of a `StackOverflowError` blamed the extension points if the application recursed by itself after it had called some of them.
- Core: `ability(definition)` and `business(definition)` of the builder accept a definition whose matcher is declared for a supertype of the param, e.g. `Object`. It was taken for an annotated object.
- Core: blank codes in `AbilityDefinition.requires` and `excludes` are refused with a message that says so.
- Admin: a username may contain a colon, and a realm any characters. With a realm in Chinese, for example, the browser did not ask for the credentials.
- Admin: the page opens whatever comes before its address: a prefix that a proxy takes off or replaces, a servlet path, or an address of the application that forwards to it. It also opens in an application that extends `WebMvcConfigurationSupport`.
- Admin: the code shown for a default implementation was empty or the wrong one for a lambda, for a source with syntax of Java 22 and later, and for nested classes that share their simple name within a file.
- Admin: one class that is too deeply nested for the parser, e.g. generated code, made all lists answer 500.
- Admin: the first request took seconds if one class is the default implementation of many extension points: its source was parsed once for each of them.
- Admin: if a class is on the classpath twice, the source of the one that is loaded is shown.
- Admin: a class whose source is not available is shown by its declarations, which included what the compiler had added: bridge methods and the bodies of lambdas. They are left out now.
- Annotation processor: `metadata.json` is UTF-8 whatever the encoding of the sources is. With `-encoding GBK`, for example, the admin could not read it. Such a project needs one clean build after upgrading, because an incremental one keeps the unreadable entries.
- Annotation processor: a compiler without the classes of javac, a damaged `metadata.json` of an earlier build, and several named modules in one run of javac no longer fail the build. In the last case the file is not written, with a warning.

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

---

<sub>CHANGELOG.md · versions up to 5.3.0 · January 2027</sub>
