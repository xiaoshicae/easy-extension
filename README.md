<p align="center">
  <img src="/doc/logo.svg" width="120" alt="Easy Extension Logo">
</p>

<h1 align="center">Easy Extension</h1>

<p align="center">
  <b>Java 扩展点框架,让复杂系统的业务扩展变简单</b>
</p>

<p align="center">
  <a href="https://central.sonatype.com/artifact/io.github.xiaoshicae/easy-extension-core"><img src="https://img.shields.io/maven-central/v/io.github.xiaoshicae/easy-extension-core?color=blue" alt="Maven Central"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-Apache%202.0-green" alt="License"></a>
  <img src="https://img.shields.io/badge/JDK-21+-orange" alt="JDK 21+">
  <img src="https://img.shields.io/badge/Spring%20Boot-4.x-brightgreen" alt="Spring Boot">
</p>

<p align="center">
  <a href="#快速开始">快速开始</a> · <a href="#核心概念">核心概念</a> · <a href="#常用用法">常用用法</a> · <a href="#配置">配置</a> · <a href="#管理后台">管理后台</a> · <a href="#升级">升级</a>
</p>

---

## 解决什么问题

一个系统接入多个业务方,每个业务方的定制逻辑不同,代码就会变成这样:

```java
if ("retail".equals(bizCode)) {
    freight = BigDecimal.ZERO;            // 零售包邮
} else if ("fresh".equals(bizCode)) {
    freight = calcColdChainFreight();     // 生鲜冷链运费
} else {
    freight = DEFAULT;
} // 促销、风控、支付……每个流程都要重复一遍
```

Easy Extension 用**扩展点**替代 if-else:通用流程只依赖接口,不同业务提供各自的实现,框架在运行时按当前请求的业务身份选择正确的那个。

```java
@Service
public class OrderService {
    @ExtensionInject
    private FreightCalcExtension freightCalc;                // 注入即用(注入动态代理，根据context调用各个business的实现)

    public void process(OrderContext ctx) {
        BigDecimal freight = freightCalc.calcFreight(ctx);   // 框架自动路由,没有 if-else
    }
}
```

## 快速开始

完整样例:[easy-extension-sample](https://github.com/xiaoshicae/easy-extension-sample)

### 1. 引入依赖

```xml
<dependency>
    <groupId>io.github.xiaoshicae</groupId>
    <artifactId>easy-extension-spring-boot-starter</artifactId>
    <version>5.3.0</version>
</dependency>
```

> 需要 JDK 21、Spring Boot 4.x。扩展点、能力、业务会从 Spring Boot 应用所在的包自动扫描;在其他包时用 `@ExtensionScan(basePackages = "...")` 补充。`@ExtensionScan` 要写在单独的 `@Configuration` 类上:写在启动类上的话,`@WebMvcTest`、`@JsonTest` 这类切片测试会启动失败。

### 2. 定义扩展点和它的默认实现

```java
@ExtensionPoint
public interface FreightCalcExtension {
    BigDecimal calcFreight(OrderContext ctx);
}

@DefaultImplementation                       // 兜底:没有业务或能力覆盖时调用
public class DefaultFreight implements FreightCalcExtension {
    public BigDecimal calcFreight(OrderContext ctx) { return new BigDecimal("10.00"); }
}
```

### 3. 定义业务

```java
@Business(code = "biz.retail")
public class RetailBusiness implements Matcher<String>, FreightCalcExtension {
    public boolean match(String bizCode) { return "biz.retail".equals(bizCode); }   // 这个请求是否属于该业务
    public BigDecimal calcFreight(OrderContext ctx) { return new BigDecimal("8.00"); }
}
```

每个业务用 `match` 认领自己的请求,新增业务只加一个类。要看订单内容才知道归谁时,见[根据订单识别业务](#根据订单识别业务)。

### 4. 告诉框架"这个请求是谁"

```java
@Bean
MatcherParamResolver<String> resolver() {
    return request -> request.getHeader("X-Biz-Code");   // 返回值就是传给 match 的参数
}
```

```yaml
easy-extension:
  session-include-path-patterns: [/checkout]             # 哪些接口要带业务身份;不配就是全部接口
```

这些接口的请求开始时,starter 选出业务并**绑定到处理线程**,请求结束时解绑。其他接口(登录、普通查询)不受影响,但在里面直接调用扩展点会报 `NO_BINDING`:新接口要用扩展点时,记得加进来。

### 5. 注入使用

```java
@RestController
public class OrderController {
    @ExtensionInject private FreightCalcExtension freight;          // 当前业务的实现

    @PostMapping("/checkout")
    public BigDecimal checkout(@RequestBody OrderContext ctx) { return freight.calcFreight(ctx); }
}
```

请求头 `X-Biz-Code: biz.retail` 得到 `8.00`。不带请求头或业务码未知时**默认报错**;想改为走默认实现(得到 `10.00`),设置 `easy-extension.allow-unknown-business=true`。

`@ExtensionInject` 可以放在字段、构造器参数、方法参数上。注入 `List<X>` 得到所有生效的实现,按优先级排列,**最后一个总是默认实现**。

**注入扩展点一律用 `@ExtensionInject`**,单个和 `List<X>` 都一样。用 `@Autowired` 或不加注解的构造器参数来注入,启动会失败(5.3.0 起):那样 `List<X>` 得到的是所有业务的 Bean,和当前业务无关。需要某一个 Bean 时,按它的类注入或加 `@Qualifier`;需要全部 Bean 时,注入 `Map<String, X>`,其中也包括框架自己的代理。

扩展点方法的返回类型和受检异常要声明为 `public`,否则注入单个 `X` 时启动失败(5.3.0 起):代理类在另一个包里,无法传递非 public 的类型。`List<X>` 里是实现本身,不做这项检查。

用 Lombok 的 `@RequiredArgsConstructor` 时,在 `lombok.config` 里加一行 `lombok.copyableAnnotations += io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject`,让构造器参数也带上字段的注解。不加的话,`List<X>` 字段在 JDK 26 及以上会有警告。Lombok 会把注解同样复制到 getter 上,而 `@ExtensionInject` 不能放在方法上,所以有这种字段的类不能再用 `@Getter`、`@Data` 或 `@Value`,否则编译报错。

到这里已经能用了,下面的内容按需再看。

**大部分接口都用扩展点?** 反过来配:不写 `session-include-path-patterns`,用 `session-exclude-path-patterns` 列出不需要业务身份的接口。`/actuator/**` 本来就不受影响,不用列。启动日志会写明生效的范围(`HTTP binding is on: ...`)。

非 Spring MVC 的入口(RPC、消息、定时任务、线程池)不会自动绑定,自己一行搞定,见[绑定的各种入口](#绑定的各种入口)。

## 用能力复用实现

多个业务都要"包邮"时,把它写成**能力**,由业务挂载。能力也有自己的 `match`,写明它**在什么条件下生效**;只有业务码往往不够判断,这时换成自己的参数类型:

```java
public record OrderMatchParam(String bizCode, String memberLevel) {}

@Ability(code = "ability.free-shipping")
public class FreeShippingAbility implements Matcher<OrderMatchParam>, FreightCalcExtension {
    public boolean match(OrderMatchParam param) { return "SVIP".equals(param.memberLevel()); }   // SVIP 会员包邮
    public BigDecimal calcFreight(OrderContext ctx) { return BigDecimal.ZERO; }
}

@Business(code = "biz.retail", abilities = {FreeShippingAbility.class, Self.class})
public class RetailBusiness implements Matcher<OrderMatchParam>, FreightCalcExtension {
    public boolean match(OrderMatchParam param) { return "biz.retail".equals(param.bizCode()); }
    public BigDecimal calcFreight(OrderContext ctx) { return new BigDecimal("8.00"); }
}
```

所有业务和能力的 `match` 用**同一个参数类型**,resolver 也改为返回它:

```java
@Bean
MatcherParamResolver<OrderMatchParam> resolver() {
    return request -> new OrderMatchParam(request.getHeader("X-Biz-Code"),
            (String) request.getAttribute("memberLevel"));          // 登录过滤器查出来放进去的
}
```

**参数里只放事实,要不要生效由能力自己判断。** 不要让请求直接传"启用哪些能力",否则调用方自己就能打开包邮。

`abilities` 的**顺序就是优先级**,越靠前越优先;`Self.class` 代表业务自己。上例包邮能力排在 `Self` 之前,所以会覆盖零售自己的运费。

> **注意**:不写 `Self.class` 时,业务自己排最前。业务和能力实现了同一个扩展点,能力在这个扩展点上就不会被选中。这种情况启动时会打印 `WARN`;如果这正是想要的顺序,显式写成 `{Self.class, FreeShippingAbility.class}` 即可消除。

## 核心概念

<img src="/doc/concept.svg" alt="核心概念">

| 概念 | 说明 |
|---|---|
| **扩展点** `@ExtensionPoint` | 接口契约,规定"做什么"(运费计算、订单校验……) |
| **能力** `@Ability` | 可被多个业务复用的实现(包邮、VIP 券……),实现 `Matcher<T>` 决定何时生效 |
| **业务** `@Business` | 接入方(零售、生鲜……),实现 `Matcher<T>` 识别请求,`abilities` 挂载能力,也可以自己实现扩展点 |
| **默认实现** `@DefaultImplementation` | 兜底。每个扩展点都有,保证永远可调用 |

**解析顺序**:`abilities` 里的能力与 `Self`(业务自身)按声明顺序 → 该扩展点的默认实现。

<img src="/doc/how-it-works.svg" alt="运行流程">

一个请求进来:**匹配业务 → 判断各能力是否生效 → 按 `abilities` 顺序排列 → 调用第一个实现了该扩展点的**。业务只需实现自己关心的扩展点,其余自动落到通用能力或默认实现。

### 默认实现的三种写法

| 扩展点 | 写法 |
|---|---|
| 只有 `void` 方法(钩子) | 什么都不用写,框架提供空实现 |
| 单方法 | lambda:`@Bean @DefaultImplementation FreightCalcExtension f() { return ctx -> TEN; }` |
| 其他 | `@DefaultImplementation` 类。一个类可以兜底多个扩展点,每个扩展点至多一个兜底 |

有返回值又没有默认实现时,**启动就会报错**,不会静默返回 `null`。

**在默认实现的基础上修改**:业务或能力不要注入自己实现的扩展点,那样拿到的就是自己,会无限递归。按类注入默认实现:

```java
@Business(code = "biz.retail")
public class RetailBusiness implements Matcher<String>, FreightCalcExtension {
    @Autowired private DefaultFreight base;

    public boolean match(String bizCode) { return "biz.retail".equals(bizCode); }
    public BigDecimal calcFreight(OrderContext ctx) { return base.calcFreight(ctx).add(BigDecimal.ONE); }
}
```

默认实现是 lambda 时没有自己的类,按 `@Bean` 方法名注入:`@Autowired @Qualifier("f") private FreightCalcExtension base;`。

### 严格模式

默认情况下,**没有匹配任何业务的请求会报错**(`NO_BUSINESS_MATCHED`);静态资源、404 和只做跳转的请求不需要业务,不受影响。设置 `easy-extension.allow-unknown-business=true` 后,无匹配时所有扩展点走默认实现。

**多个业务同时匹配,任何模式下都报错**(`MULTIPLE_BUSINESSES_MATCHED`):每个业务的 `match` 只认领属于自己的请求,重叠说明 `match` 写得有问题,框架不会替你挑一个。

## 常用用法

### 绑定的各种入口

绑定属于**当前线程**,在一次调用开始的地方做一次,往下的调用都能读到:

| 入口 | 写法 |
|---|---|
| Spring MVC 请求 | 声明 `MatcherParamResolver` Bean,自动绑定 |
| RPC、消息消费、定时任务、测试 | `context.runWith(param, () -> ...)`,要返回值用 `callWith` |
| 线程池、`CompletableFuture` | `pool.submit(context.wrap(task))`,或 `context.executor(pool)` |
| Spring `@Async` | `easy-extension.async-propagation=true` |
| 响应式 | 显式传递 `Resolution`,用到时 `context.callWith(resolution, ...)` |

```java
@KafkaListener(topics = "orders")
public void onOrder(OrderMessage msg) {
    context.runWith(new OrderMatchParam(msg.getBizCode(), msg.getMemberLevel()), () -> orderService.handle(msg));
}
```

框架背后做了什么、各种入口(含 gRPC)的完整写法、怎么看日志和排查 `NO_BINDING`,见 [绑定指南](doc/binding.md)。

### 根据订单识别业务

业务码可以由调用方传来,也可以由 `match` 根据订单算出来。这时把订单本身作为匹配参数:下单时识别一次,把业务码存到订单上,后面的流程直接用。

```java
@Business(code = LiveBusiness.CODE)
public class LiveBusiness implements Matcher<Order>, FreightCalcExtension {
    static final String CODE = "biz.live";

    public boolean match(Order order) {
        if (order.getBizCode() != null) {
            return CODE.equals(order.getBizCode());      // 订单上已有业务码(下单时存的,或调用方传的):只比码
        }
        return "live-room".equals(order.getChannel());   // 还没有:根据订单算
    }
    public BigDecimal calcFreight(OrderContext ctx) { return new BigDecimal("6.00"); }
}
```

```java
context.runWith(order, () -> {                           // 下单:识别出业务,存到订单上
    order.setBizCode(context.current().trace().matchedBusinessCode());
    orderService.place(order);
});

context.runWith(order, () -> orderService.refund(order)); // 支付、退款:写法相同,用的是订单上的业务码
```

- **每个业务都要先比码,再计算。** 漏了的话,带着别的业务码的订单也可能命中它,两个业务同时匹配就会报错;下单后渠道变了,退款时又会找不到它。业务多时,把这个判断收进 `Order` 的一个方法里。
- **`match` 里只看订单上已有的字段,不要查库、调远程或调用扩展点,并且要判空。** 每次绑定都会把所有业务的 `match` 问一遍,其中一个抛异常,别的业务也会失败。
- **能力每次绑定都会重新判断。** 会员等级这类条件要以下单时为准的话,也要存到订单上。
- **入口都像上面这样拿到订单再 `runWith`,就不用声明 `MatcherParamResolver`**,也没有路径要配。还有接口靠请求头识别业务时,resolver 返回的也得是 `Order`(一个应用只有一种匹配参数),只填业务码就行;拿到订单才绑定的接口不要放进绑定范围。

### 编程式调用

```java
@Autowired ExtensionContext<OrderMatchParam> context;

context.runWith(orderParam, () -> {                         // 绑定到当前线程,结束后恢复,可嵌套
    String risk = context.invoke(RiskControlExtension.class, e -> e.check(ctx));            // 第一个实现
    List<String> channels = context.invokeAll(NotifyExtension.class, e -> e.channels(ctx)); // 所有实现
    BigDecimal total = context.invokeReduce(PromotionCalcExtension.class,
            e -> e.calc(ctx), BigDecimal.ZERO, BigDecimal::add);                            // 聚合
});
```

`invokeAll`、`invokeReduce` 和 `List<X>` 一样**包含默认实现**。上面的求和里,`PromotionCalcExtension` 的默认实现应返回 `BigDecimal.ZERO`,否则会多算一笔。

不想依赖线程绑定时,`context.resolve(param)` 返回**不可变快照** `Resolution`,线程安全,可显式传递(跨线程、响应式场景);要在另一个线程里使用,`context.runWith(resolution, ...)`。同一请求需要多个身份时,持有多个 `Resolution`。

### 不使用 Spring

core 只依赖 JDK 和 slf4j:

```java
ExtensionContext<OrderMatchParam> context = ExtensionContext.<OrderMatchParam>builder()
        .extensionPoint(FreightCalcExtension.class)
        .defaultImplementation(new DefaultFreight())
        .ability(new FreeShippingAbility())
        .business(new RetailBusiness())
        .build();        // 一次性校验全部装配,失败整体失败;产物不可变
```

### 能力的依赖与互斥

```java
@Ability(code = "ability.installment", requires = RiskControlAbility.class)   // 必须同时挂载
@Ability(code = "ability.free-shipping", excludes = RapidDeliveryAbility.class) // 不能同时挂载
```

装配时校验,违反则启动失败。

### 给扩展点加切面

注入的扩展点是代理,调用再转给选中的实现,两者都是 Spring Bean。切点写在**扩展点接口**上时,一次调用会触发**两次**:代理一次,实现一次。计数、耗时、日志这类切面会重复,所以要跳过代理:

```java
@Around("execution(* com.example.Pay.*(..))")
public Object record(ProceedingJoinPoint call) throws Throwable {
    if (Proxy.isProxyClass(call.getTarget().getClass())) {   // java.lang.reflect.Proxy
        return call.proceed();                               // 注入的代理,它会再调用选中的实现
    }
    ...
}
```

只关心某一类实现时,也可以在切点里加上 `&& @within(io.github.xiaoshicae.extension.core.annotation.Business)`,能力和默认实现换成 `@Ability`、`@DefaultImplementation`。用 lambda 写的默认实现没有注解,这样匹配不到。不要只写 `@within(...)`,否则 `match` 方法也会触发切面。

**缓存注解(`@Cacheable`)加在实现类的方法上,不要加在扩展点接口上。** 加在接口上时,缓存的是代理的结果,键里没有业务,业务 B 会拿到业务 A 的结果。每个实现用各自的缓存名。

### 排查"为什么选了这个实现"

```java
Resolution r = context.resolve(param);
r.trace();                                   // 命中的业务、解析链、被跳过的能力、耗时
r.explain(FreightCalcExtension.class);       // 该扩展点的所有候选,以及最终选了谁
context.catalog();                           // 全部扩展点/能力/业务/默认实现的只读元数据
context.isBound();                           // 当前线程有没有绑定;context.current() 可以直接打印
```

报 `NO_BINDING`(当前线程没有绑定)时,按 [绑定指南](doc/binding.md#6-出问题时怎么查) 里的清单逐条检查。

要看每次请求的匹配过程日志:

```yaml
logging.level.io.github.xiaoshicae.extension.core.internal.Resolver: DEBUG
```

### 写测试

`@SpringBootTest` 里用 `runWith` 指定业务:

```java
@SpringBootTest
class RetailFreightTest {
    @Autowired ExtensionContext<String> context;
    @ExtensionInject FreightCalcExtension freight;

    @Test
    void retailPaysEight() {
        context.runWith("biz.retail", () -> assertEquals(new BigDecimal("8.00"), freight.calcFreight(new OrderContext())));
    }
}
```

`@WebMvcTest` 不加载框架,`@ExtensionInject` 字段会是 `null`。控制器改用构造器注入,测试里直接 mock 扩展点:

```java
@RestController
public class OrderController {
    private final FreightCalcExtension freight;

    public OrderController(@ExtensionInject FreightCalcExtension freight) { this.freight = freight; }

    @PostMapping("/checkout")
    public BigDecimal checkout(@RequestBody OrderContext ctx) { return freight.calcFreight(ctx); }
}

@WebMvcTest(OrderController.class)
class OrderControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean FreightCalcExtension freight;

    @Test
    void checkout() throws Exception {
        when(freight.calcFreight(any())).thenReturn(new BigDecimal("8.00"));
        mvc.perform(post("/checkout").contentType(APPLICATION_JSON).content("{}")).andExpect(content().string("8.00"));
    }
}
```

测试专用的业务放在应用的包之外,用 `@Import` 引入。放在应用的包里会被扫描到,混进其他测试,写成测试类的内部类也一样。

## 配置

| 配置项 | 默认 | 说明 |
|---|---|---|
| `easy-extension.allow-unknown-business` | `false` | 无业务匹配时是否放行(放行则走默认实现) |
| `easy-extension.session-include-path-patterns` | 空(全部) | 只对这些路径(Ant 风格)绑定业务身份,如 `/api/**` |
| `easy-extension.session-exclude-path-patterns` | 空 | 不绑定业务身份的路径(Ant 风格),如 `/login`,在包含之后排除;管理后台自身的路径始终排除 |
| `easy-extension.async-propagation` | `false` | 让 `@Async` / `applicationTaskExecutor` 的任务沿用提交者的业务绑定 |
| `easy-extension.enable-session-auto-cleanup` | `true` | 请求结束兜底清理线程上残留的绑定 |
| `easy-extension.matcher-param-type` | 自动推导 | 显式指定匹配参数类型 |
| `easy-extension.admin.enable` | `false` | 管理后台开关(引入 admin 依赖后),只有 `true` 才启用 |
| `easy-extension.admin.path` | `/easy-extension-admin` | 管理后台访问路径,不能是根路径 `/` |
| `easy-extension.admin.auth.basic.username` / `password` | 空 | 配置后启用 Basic 认证；两者须同时配置，只配一个会启动失败 |
| `easy-extension.admin.allowed-origins` | 空 | 允许跨域调用后台 API 的来源;为空时后台不添加跨域规则(应用自己的全局规则仍然有效);后台页面与 API 同源,不需要配置 |
| `easy-extension.admin.extension-point-order` | 空 | 扩展点在后台的展示顺序 |

## 管理后台

可视化查看扩展点、能力、业务,以及同一扩展点上多个实现的冲突。

```xml
<dependency>
    <groupId>io.github.xiaoshicae</groupId>
    <artifactId>easy-extension-admin-spring-boot-starter</artifactId>
    <version>5.3.0</version>
</dependency>
```

后台默认关闭,在需要的环境里打开:

```yaml
easy-extension:
  admin:
    enable: true
    auth.basic: { username: ops, password: "${ADMIN_PASSWORD}" }   # 5.3.0 起,没有设置这个变量时启动失败
```

默认访问 `/easy-extension-admin`。反向代理把这段路径改成别的名字时(例如对外是 `/shop-admin`),用末尾带斜杠的地址打开:`/shop-admin/`。

![管理后台](/doc/admin-extension.png)

部署后的应用里没有源文件,后台只能显示方法签名。要看到源码和注释,在定义扩展点、能力、业务的模块里加上注解处理器 `easy-extension-annotation-processor`,见 [Wiki](https://github.com/xiaoshicae/easy-extension/wiki/管理后台#源码展示)。编译参数里有 `-Xlint:all -Werror` 时,改成 `-Xlint:all,-processing`,否则 javac 会因为没有处理器认领注解而报错。

> **安全提示**:管理后台会展示扩展点、能力、业务的**源码**。启用后**不配置认证就不做任何校验**(启动时会打印 `WARN`),在外部可以访问到的环境里启用时,请配置 `easy-extension.admin.auth.basic`,或注册自己的 `AdminAuthenticationProvider` 接入 Spring Security。

## IDE 插件

IntelliJ IDEA 插件 **Easy Extension**(JetBrains Marketplace,需要 4.x 对应版本):在扩展点、能力、业务、`@ExtensionInject` 处显示导航图标,并提供扩展点拓扑视图。

## 升级

**4.x → 5.0**:识别业务只剩每个业务自己的 `match`,删除了 `BusinessResolver`、`BusinessSelector` 和 `business-match-order`,多个业务同时匹配一律报错。见 [迁移指南](doc/migration-5.0.md)。

**3.x → 4.0**:

4.0 **不向后兼容**。概念不变,表达方式变了:`abilities` 改为能力类的有序数组、默认实现按扩展点兜底、`MatcherParamResolver` 取代手写 Interceptor 和 session API、`ExtensionContext` 不可变且无运行期注册。步骤和对照表见 [迁移指南](doc/migration-4.0.md),变更清单见 [CHANGELOG](CHANGELOG.md),设计说明见 [design-4.0.md](doc/design-4.0.md)。

## 文档

[Wiki](https://github.com/xiaoshicae/easy-extension/wiki) · [完整样例](https://github.com/xiaoshicae/easy-extension-sample) · [Go 版本](https://github.com/xiaoshicae/go-easy-extension)

## License

[Apache 2.0](LICENSE)

---

<sub>README.md · 适用于 5.3.0 及以上 · 2027 年 1 月</sub>
