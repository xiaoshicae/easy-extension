# 设计理念与原则

> **改框架行为、公共 API、默认值,或提任何设计建议之前,先读这份。**
> 这里只写"为什么这样设计"和已经定下的取舍。用法和规格见 `README.md`、`doc/binding.md`、`doc/migration-*.md`;与代码不一致时以代码为准。

## 框架解决什么

一个系统接入多个业务方,每个业务方都有定制逻辑时,用扩展点替代散落各处的 if-else。

- **平台**定义扩展点(接口)和默认实现,并提供可复用的能力。
- **业务方**只写自己的一个 `@Business` 类,说明三件事:哪些请求归我(`match`)、挂哪些能力、谁排在前面(`abilities` 的顺序)。
- **流程代码**只调用扩展点,不知道、也不判断当前是哪个业务。

判断一个改动对不对,先问:**新增一个业务,是不是仍然只需要新增那一个类?** 如果要回头改流程代码、集中的映射表或全局配置,就违背了框架的目的。

## 运行模型:三个时刻

| 时刻 | 做什么 | 从哪里读起 |
|---|---|---|
| 启动 | 校验全部装配,冻结成不可变的 `ExtensionContext` | core 的 `Assembler`、starter 的 `DeferredExtensionContext` |
| 请求入口 | 解析**一次**:先问业务的 `match`,再按 `abilities` 顺序问所挂能力的 `match`,生效的排成一条链,即 `Resolution`;`Binding` 把它挂到当前线程 | core 的 `Resolver`、starter 的 `ExtensionSessionInterceptor` |
| 每次调用 | 只查这条链,不再匹配。`X` 取第一个实现,没有就用默认实现;`List<X>` 取全部,默认实现在最后 | core 的 `DefaultResolution`、`ExtensionProxies` |

由此得到、不能破坏的性质:

- 同一个请求里,所有扩展点看到同一个业务、同一组能力。
- 一次解析中,每个业务的 `match` 恰好调用一次;能力只有被命中的业务挂载了才会被问。没有业务命中,就没有任何能力生效。
- 已注册的扩展点永远可调用,调用方不需要判空。

## 原则

### 1. 新增业务只改一处

业务靠自己的 `match` 认领请求。5.0 删除了 `BusinessResolver`、`BusinessSelector` 和 `business-match-order`,因为集中的 resolver "会长成一个集中的 `switch`,新增业务要回头改它——这正是扩展点要消灭的 if-else"(`doc/migration-5.0.md`)。不要以任何形式加回集中的业务注册、映射或排序。

### 2. 两种注入回答两个不同的问题

| 写法 | 回答的问题 | 得到什么 |
|---|---|---|
| `@ExtensionInject` 的 `X`、`List<X>` | 这次请求谁生效 | 当前请求生效的实现;`List` 按顺序,默认实现在最后 |
| 普通注入:按类、`@Qualifier`、`Map<String, X>` | 容器里有哪些 Bean | 指定的 Bean;`Map` 里是所有实现类的 Bean,**还包括框架自己的代理** |

- `@ExtensionInject` 从 1.0 起就是这个语义。不要用普通注入代替它,也不要让普通的 `List<X>` 悄悄变成当前请求生效的实现。
- **注入扩展点一律用 `@ExtensionInject`,单个和 `List` 都一样,否则启动失败(5.3.0 起)。** 不加注解时,单个 `X` 拿到的也会是代理(`@Primary`),`List<X>` 却是所有 Bean,混用会误导。检查在 `ExtensionInjectAutowireCandidateResolver`,`MissingExtensionInjectTest` 列出了哪些写法报错、哪些不受影响。
- 这项检查**宁可漏,不可误报**:误报会让正常的应用起不来。向容器要 Bean 的写法(按类、`@Qualifier`、`Map<String, X>`、`ObjectProvider<X>`、应用自己的 `List<X>` Bean)和没法加注解的写法(泛型父类的 `T`、Lombok 生成的构造器)都要放行;与扩展点无关的注入点,连泛型参数都不要读。
- 报错**不能被吞掉**:类里有别的构造器时 Spring 会换一个,Hibernate 会自己创建没有注入的实体监听器。所以 `Refusals` 记下拒绝过的注入点,所有单例就绪后再让启动失败;启动之后才创建的 Bean 来不及,至少留下一条 `ERROR` 日志。
- 代理 Bean 的 `setPrimary(true)` 要保留,不能靠去掉它来禁止普通注入:去掉后 Spring 改按字段名挑选,字段恰好和某个业务的 Bean 同名时,所有请求都得到那个业务的实现,而且不报错。
- starter 只在 `@ExtensionInject` 的 `X` 和 `List<X>` 上接管注入。写在其他类型上,字段和参数都启动报错(`ExtensionInjectAnnotationBeanPostProcessor`、`ExtensionInjectAutowireCandidateResolver`、`ExtensionInjectParameterTest`)。`Optional<X>`、`ObjectProvider<X>` 参数除外,里面就是 `X` 的代理;里面写别的(如 `List<X>`)同样报错(5.3.1 起),其中 `ObjectProvider` 要到取用时才报,因为 Spring 在那之前不查找。有两处不报错:没扫描到的扩展点照常为空,库靠它们支持可有可无的扩展点;`ObjectProvider<X>` 的 `stream()` 和遍历仍是所有 Bean,这是 Spring 的含义,也是按顺序取所有 Bean 的写法。

### 3. 实现冲突是预期之中的,用顺序解决

挂能力相当于多继承,同一个扩展点有多个实现很正常。框架要做的是让顺序写得明确、看得见,而不是禁止冲突。

- 位置即优先级,不用数字。`Self.class` 标记业务自身的位置;没写 `Self` 时业务排最前,延续 3.x 的默认值。
- 隐式顺序遮住了某个能力时打 `WARN`,不报错(`ShadowedAbilityWarningTest`)。
- 排查手段:`Resolution.explain`、`Resolution.trace`、管理后台的冲突分析。

### 4. 尽早报错,不替用户猜

- **启动时**:缺默认实现、code 重复、挂了未注册的能力、`requires`/`excludes` 矛盾、类型层次里有未注册的扩展点,一律 `RegistrationException`。
- **注入时**:扩展点没加 `@ExtensionInject` 报错;没扫描到的扩展点报错,不随便给一个实现;单个 `X` 的方法返回或抛出非 public 类型报错;`MatcherParamResolver` 只能有一个。
- **请求时**:多个业务匹配在任何模式下都报错;一个都没有,在严格模式(默认)下报错,静态资源、404 和只做跳转的请求除外;没有绑定报 `NO_BINDING`。
- 报错信息要写清怎么改。

反例是 3.x:从父类或子接口继承来的实现会静默回落到默认实现,出了错也看不出来(`doc/design-4.0.md` 第 1 节)。

### 5. 解析结果是值,绑定是环境

- `Resolution` 是不可变快照,线程安全,可以显式传递;不跨请求缓存。
- `Binding` 只负责把它挂到当前线程:可嵌套,必须由打开它的线程关闭。
- 不隐式传播:换线程要显式使用 `wrap` / `executor` / `async-propagation`(默认关闭)。
- starter 只自动绑定 Spring MVC 请求。其他入口(RPC、消息、定时任务)都是同一种写法:`runWith` / `callWith`。

### 6. 一件事一种写法,一个开关一种含义

"少一种心智模型"是 5.0 删掉那几个 SPI 的理由之一。加配置项、加 SPI、加第二种写法之前,先确认现有写法确实做不到。

### 7. 默认值取安全的一侧

漏配时应当是"用不了",而不是"放行"或"暴露"。这一条由已有的选择归纳而来:业务匹配默认严格("明确每次请求的业务身份"),后台允许跨域的来源默认为空,Basic 认证只配一半会启动失败。

管理后台也默认关闭:依赖随 jar 进入所有环境,开关却是按环境配的,漏配时应当是看不到页面,而不是暴露源码。后台的页面文件不放在 `META-INF/resources` 下:那里的文件由 Spring Boot 直接提供,不受开关控制。

### 8. core 不依赖 Spring,starter 只做适配

依赖方向见 `multi-module.md`。两个直接后果:

- 注解不能带 `@Component`,由 starter 扫描,把能力、业务、默认实现注册为普通 Bean。
- starter 等所有单例就绪后才构建上下文,所以能力和业务自己也能用 `@ExtensionInject` 而不会循环依赖。代价是构造器和 `@PostConstruct` 里不能使用上下文。

## 已定的取舍

没有新的理由,不要重新提出相反的方案。

| 取舍 | 依据 |
|---|---|
| 上下文构建后不可变,不做运行期注册,也不做业务动态加载 | `doc/design-4.0.md` 第 2 节;动态加载有风险,维护者 2026-12-30 决定暂不做 |
| 不加回 `BusinessResolver`、`BusinessSelector`、`business-match-order` | `doc/migration-5.0.md` |
| 不加回数字优先级和 `"code::n"` 字符串 | `doc/design-4.0.md` 第 1 节 |
| 不删 `@ExtensionInject`,不让普通的 `List<X>` 注入变成它的效果 | 原则 2;2026-12 提过,因违背设计而撤回 |
| 注入扩展点一律用 `@ExtensionInject`,不加注解就启动失败,从 5.3.0 开始,不先告警一个版本,也不为此发 6.0 | 原则 2。单个能用 `@Autowired`、`List` 不能,会误导。代价是这样写的应用升级后要先改代码才能启动,`CHANGELOG.md` 里标了 BREAKING CHANGE。维护者 2027-01-02 决定;`MissingExtensionInjectTest` |
| `@ExtensionInject List<X>` 末尾总有默认实现,不会为空 | `Resolution.all` 的 Javadoc |
| 没写 `Self` 只告警,不让启动失败 | 原则 3;`ResolutionTest`、`ShadowedAbilityWarningTest` |
| 绑定范围内没匹配到业务,在入口就失败;返回什么状态码由应用的 `@ExceptionHandler` 决定 | `doc/binding.md`;`MinimalSetupTest`、`BindingTransparencyTest` |
| 上一条的例外:静态资源、404 和只做 `forward:` / `redirect:` 的视图控制器,没匹配到业务时照常返回,不绑定 | 它们不执行应用的代码,原来连首页都是 500。严格模式不是访问控制。维护者 2026-12-30 确认;`StaticContentTest`、`WebTest` |
| `MatcherParamResolver` 的返回类型和业务的 `Matcher<T>` 对不上,只告警,不让启动失败 | 应用可能还有别的入口能正常工作;原型做成启动失败时,有两类正常应用起不来(`MatcherParamResolverTypeTest`) |
| 扩展点调用自己造成的无限递归不设层数上限,真溢出时才在异常里说明原因和改法 | 固定上限会误伤正常的深递归,栈小时又等不到上限就先溢出(`ProxyTest`、`BuildOnDefaultTest`) |
| `@ExtensionInject` 写在不支持类型的参数上(如 `Set<X>`),5.3.0 起启动失败,和写在字段上一样 | 5.2.0 只告警,原定 6.0 才失败;维护者 2027-01-02 决定提前,不发 6.0;`ExtensionInjectParameterTest` |
| 扩展点的方法返回或抛出非 public 类型时,只拒绝用 `@ExtensionInject` 注入单个 `X`;`List<X>`、`Map<String, X>`、`Optional<X>`、`ObjectProvider<X>`、`context.proxy` 都不检查 | 代理类在另一个包里,这样的调用会以 `IllegalAccessError` 结束。检查不能放在创建代理时:有的组件启动时对每个 Bean 调一遍 `getBean`,只用 `List<X>` 的应用也会因此建出代理而起不来。5.2.0 要到调用时才出错,5.3.0 起启动失败,维护者 2027-01-02 决定;`HiddenTypesTest` |
| 扫描不使用 Spring Boot 的 `TypeExcludeFilter`:写在测试类里面的 `@Business` 会被其他测试扫到,`@ExtensionScan` 写在启动类上时切片测试启动失败。两者都只在文档里说明 | 原型只改 4 行,现有测试全部通过,但有两种写法的测试会失效:靠扫描找到自己内部类的,以及在切片测试里手工引入 `EasyExtensionAutoConfiguration` 的。维护者 2027-01-02 确认 |
| 管理后台只有 `easy-extension.admin.enable=true` 才启用,不做"配了认证就自动启用" | 原则 6、7;维护者 2026-12-30 决定;`AdminWebTest` |

## 提设计建议之前

1. **先查原来的理由**:Javadoc、测试名、`CHANGELOG.md`、`doc/`、已合并 PR 的说明。更早的在仓库外:Wiki 仓库的历史(4.0 改写之前的原版是 commit `a6ac9c1`)和 `easy-extension-sample`。
2. **区分"写明的理由"和"自己的推断"**:前者附出处,后者标明。查不到就问维护者,不要替维护者编理由。
3. **逐条对照上面的原则和取舍**:有冲突就说明冲突在哪,由维护者决定。
4. **如实报告原型弄坏了哪些现有测试**:这些测试钉住了设计,它们失败通常说明建议违背了设计,而不是测试过时。
5. **不要照着 `doc/design-4.0.md` 写代码**:它是 4.0 时的规格,仍写着 5.0 已删除的 `BusinessResolver`、`BusinessSelector`、`BUSINESS_NOT_FOUND` 和 `business-match-order`。

---
`design-principles.md`,适用于 5.1.0 之后的版本,2027 年 1 月
