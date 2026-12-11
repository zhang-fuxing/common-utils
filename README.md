# common-utils

日常开发中常用的 Java 工具类集合，目前包含字符串格式化、Map 构建与转换、数据大小格式化、数字解析、反射、Lambda 名称提取、控制台进度条以及 LibreOffice 文档转换能力。

## 特性

- **三种占位符风格**：顺序 `{}`、索引 `{0}`、命名 `{name}`，满足不同场景
- **支持转义**：`\{` 输出字面量 `{`，不会误伤 Windows 路径
- **容错优先**：参数不够或索引越界时，占位符原样保留，不抛异常（适合日志、模板场景）
- **null 可控**：参数为 `null` 时输出 `"null"` 还是空字符串，由实例配置决定
- **数据大小格式化**：字节数转 `1.5 KB` 这类可读文本，支持 1024 / 1000 进制、小数位数与空格配置；也能反向解析 `300MB` 并在各单位间互转
- **数字解析与转换**：把任意对象解析为 Byte / Short / Integer / Long / Float / Double / BigInteger / BigDecimal；`parseXxx` 严格校验，`toXxx` 宽松转换，支持默认值与 null 安全
- **反射工具**：字段读写、方法调用、构造实例；自动处理继承、私有成员、重载与变长参数，并按 JDK 版本选择访问策略
- **Lambda 名称提取**：通过可序列化方法引用获取方法名，并按 JavaBean 规则推导字段名
- **控制台进度条**：内置 9 种文本样式，支持自定义字符、宽度、百分比与附加文本；可原地刷新，并提供进度变化钩子
- **文档转换**：一个 client 即可把 Word / Excel / 文本转成 PDF（或同模块的 docx / xlsx / HTML 等）并写入 `OutputStream`，无需引入 LibreOffice 的 Java 依赖；Spring Boot 环境自动装配
- **多文档合并**：装饰器模式实现，不改变原有客户端；按顺序把多个文档合成一个 PDF（非 PDF 先转换再合并），合并能力可选、可拆卸
- **转换缓存**：相同任务直接复用上次产物，可配源文件校验方式（内容哈希 / 路径 / 自动）、有效期与空闲自动清理；支持单次跳过或强制刷新缓存

## 环境要求

- 编译基线为 Java 17，`pom.xml` 通过 `maven.compiler.release=17` 约束字节码版本；本仓库在 JDK 17 + Maven 3.9 下构建验证通过
- Spring Boot 相关能力面向 Spring Boot 2.7.x / 3.x，依赖以 `provided` + `optional` 引入，不会传递给使用方；注意本库字节码基线是 17，Boot 2.7 应用同样需要运行在 JDK 17+
- 测试基于 JUnit 5（Jupiter），通过 `mvn test` 运行
- `LibreOfficeClient` 需要本机安装 LibreOffice，未安装时不影响编译和其他工具类使用
- 多文档合并依赖 Apache PDFBox（`org.apache.pdfbox:pdfbox`，可选依赖，本库不会传递给使用方）；不用合并功能就不需要引入，Spring Boot 场景下也只有在开启 `merge-enabled` 时才需要

## 快速开始

### 源码构建

```bash
git clone git@github.com:zhang-fuxing/common-utils.git
cd common-utils
mvn clean install
```

### 通过 JitPack 使用

在 `pom.xml` 中添加 JitPack 仓库：

```xml
<repositories>
    <repository>
        <id>jitpack.io</id>
        <url>https://jitpack.io</url>
    </repository>
</repositories>
```

然后添加依赖：

```xml
<dependency>
    <groupId>com.github.zhang-fuxing</groupId>
    <artifactId>common-utils</artifactId>
    <version>0.0.11</version>
</dependency>
```

Gradle：

```groovy
repositories {
    maven { url 'https://jitpack.io' }
}

dependencies {
    implementation 'com.github.zhang-fuxing:common-utils:0.0.11'
}
```

> JitPack 会在标签首次被请求时自动构建。构建状态可在
> [https://jitpack.io/#zhang-fuxing/common-utils](https://jitpack.io/#zhang-fuxing/common-utils) 查看；
> 构建完成前依赖可能暂时无法下载。

## StringFormat 字符串格式化

### 顺序占位符 `{}`

```java
StringFormat sf = new StringFormat();

sf.format("hello, {}!", "world");            // hello, world!
sf.format("a={}, b={}", 1, 2);               // a=1, b=2

// 参数不足：多出来的占位符原样保留
sf.format("a={}, b={}", 1);                  // a=1, b={}

// 参数多余：多余的参数被忽略
sf.format("a={}", 1, 2, 3);                  // a=1
```

### 索引占位符 `{0}`

索引从 `0` 开始，可以重复引用、顺序任意：

```java
sf.formatByIndex("hello, {0}!", "world");    // hello, world!
sf.formatByIndex("b={1}, a={0}", 1, 2);      // b=2, a=1
sf.formatByIndex("{0}-{0}-{0}", "x");        // x-x-x

// 越界或非法形式：原样保留
sf.formatByIndex("a={0}, b={1}", 1);         // a=1, b={1}
sf.formatByIndex("a={01}, b={}", 1);         // a={01}, b={}
```

### 命名占位符 `{name}`

参数按 **key、value 成对**传入（个数为奇数会抛 `IllegalArgumentException`）：

```java
sf.formatByNamed("hello, {name}!", "name", "world");          // hello, world!
sf.formatByNamed("{name} {age}", "name", "zhang", "age", 18);  // zhang 18
sf.formatByNamed("{name}-{name}", "name", "zhang");            // zhang-zhang

// 未提供的 key：原样保留
sf.formatByNamed("hello, {name}!", "other", "x");              // hello, {name}!
```

key 允许字母、数字、下划线、`$`、点、中划线；`{}`、`{na me}` 这类非法形式按普通文本处理。

### 转义

| 写法 | 输出 | 说明 |
|---|---|---|
| `\{` | `{` | 转义占位符起始符 |
| `\\` | `\` | 转义反斜杠本身 |
| 其它位置的 `\` | 原样保留 | 保护 `C:\Users\admin` 这类路径 |

```java
sf.format("hello, \\{}!", "world");          // hello, {}!
sf.format("a\\\\{}b", 1);                    // a\1b
sf.format("C:\\Users\\admin");               // C:\Users\admin
```

> 注意：`\{` 始终被当作转义，所以路径后紧跟占位符时要写 `\\{name}` 才能替换。

### null 值处理

默认输出 `"null"`，与 `String.valueOf` 一致；需要输出空字符串时：

```java
new StringFormat("").format("hello, {}!", (Object) null);   // hello, !

sf.setNullValue("N/A");
sf.format("hello, {}!", (Object) null);                     // hello, N/A!
```

`setNullValue(null)` 等价于输出空字符串。

## FormatUtils 静态门面

不想 new 实例时可以直接调用静态方法：

```java
FormatUtils.formatString("hello, {}!", "world");
FormatUtils.formatStringByIndex("hello, {0}!", "world");
FormatUtils.formatStringByNamed("hello, {name}!", "name", "world");

FormatUtils.formatDataSize(1536);               // 1.5 KB
FormatUtils.formatDataSize(1536, 0);            // 2 KB
FormatUtils.parseDataSize("300MB");             // 314572800
FormatUtils.convertDataSize("300MB", "GB");     // 0.29 GB
```

## DataSizeFormat 数据大小格式化

把字节数格式化为可读文本，默认 1024 进制、保留 2 位小数并去掉末尾多余的 0：

```java
DataSizeFormat f = new DataSizeFormat();

f.format(0);                 // 0 B
f.format(1023);              // 1023 B
f.format(1536);              // 1.5 KB
f.format(1234567);           // 1.18 MB
f.format(-1536);             // -1.5 KB
f.format(Long.MAX_VALUE);    // 8 EB
```

单位依次为 `B`、`KB`、`MB`、`GB`、`TB`、`PB`、`EB`，配置项均可链式调用：

```java
new DataSizeFormat().setScale(0).format(1536);                      // 2 KB     小数位数
new DataSizeFormat().setSpace(false).format(1536);                  // 1.5KB    去掉数值与单位间的空格
new DataSizeFormat().setStripTrailingZeros(false).format(1024);     // 1.00 KB  保留末尾的 0
new DataSizeFormat(DataSizeFormat.DECIMAL_BASE, 2).format(1500);    // 1.5 KB   改用 1000 进制
```

`Utils` 里也提供了默认配置的快捷方法：

```java
Utils.formatDataSize(1536);      // 1.5 KB
Utils.formatDataSize(1536, 0);   // 2 KB
```

### 智能解析与单位换算

用户输入的 `300MB` 这类文本可以直接解析成字节数，也能在任意单位间互转：

```java
DataSizeFormat f = new DataSizeFormat();

f.parse("300MB");                              // 314572800
f.parse("1.5 GB");                             // 1610612736
f.parse("1024");                               // 1024（不带单位按字节）
f.parse("-1.5kb");                             // -1536
f.parse("512字节");                             // 512

f.format(314572800, DataSizeUnit.GB);          // 0.29 GB    强制单位输出
f.convert("300MB", DataSizeUnit.GB);           // 0.29 GB    解析 + 换算
f.convertTo("300MB", DataSizeUnit.GB);         // 0.29296875 换算后的数值
f.toUnit(314572800, DataSizeUnit.MB);          // 300
```

单位写法宽松，忽略大小写：`B`、`KB`、`MB`、`GB`、`TB`、`PB`、`EB` 为标准写法，同时支持单字母（`K`/`M`/`G`）、IEC（`KiB`/`MiB`）和中文（`字节`/`兆字节`）。单位倍数由实例的进制决定，所以 `parse(format(bytes)) == bytes` 恒成立（`toUnit` / `convertTo` 返回精确值，取整只发生在 `format`）。

`Utils` 的快捷方法：

```java
Utils.parseDataSize("300MB");           // 314572800
Utils.convertDataSize("300MB", "GB");   // 0.29 GB
```

## NumberParse 数字解析与转换

把任意对象解析为指定的数字类型，覆盖 8 种常用类型。`NumberParse` 提供两套语义：

- `parseXxx`：严格解析，值必须精确且在目标类型范围内，失败抛 `NumberFormatException`
- `toXxx`：宽松转换，按 `Number.byteValue()` / `intValue()` 等窄化语义处理，允许小数截断和溢出回绕，失败返回 `null`

### 严格解析

每种类型提供三个方法：

| 类型 | 严格解析（失败抛 `NumberFormatException`） | 带默认值 | 失败返回 null |
|---|---|---|---|
| `Byte` | `parseByte(Object)` | `parseByte(Object, Byte)` | `parseByteOrNull(Object)` |
| `Short` | `parseShort(Object)` | `parseShort(Object, Short)` | `parseShortOrNull(Object)` |
| `Integer` | `parseInt(Object)` | `parseInt(Object, Integer)` | `parseIntOrNull(Object)` |
| `Long` | `parseLong(Object)` | `parseLong(Object, Long)` | `parseLongOrNull(Object)` |
| `Float` | `parseFloat(Object)` | `parseFloat(Object, Float)` | `parseFloatOrNull(Object)` |
| `Double` | `parseDouble(Object)` | `parseDouble(Object, Double)` | `parseDoubleOrNull(Object)` |
| `BigInteger` | `parseBigInteger(Object)` | `parseBigInteger(Object, BigInteger)` | `parseBigIntegerOrNull(Object)` |
| `BigDecimal` | `parseBigDecimal(Object)` | `parseBigDecimal(Object, BigDecimal)` | `parseBigDecimalOrNull(Object)` |

```java
NumberParse.parseInt(" 123 ");                       // 123
NumberParse.parseInt(123L);                          // 123
NumberParse.parseInt(new BigDecimal("123.00"));      // 123
NumberParse.parseInt("abc", 0);                      // 0
NumberParse.parseIntOrNull("abc");                   // null

NumberParse.parseLong("1234567890123");              // 1234567890123
NumberParse.parseBigInteger("12345678901234567890"); // 12345678901234567890
NumberParse.parseBigDecimal("123.45");               // 123.45
```

严格解析规则：

- 字符串先去除首尾空白，再交给目标类型的标准解析方法；
- 输入本身是 `Number` 时按数值转换，整型目标会校验“必须是整数”和“必须在目标类型范围内”，例如 `parseInt(new BigDecimal("123.00"))` 返回 `123`，`parseInt(1.5)` 抛异常；
- 其他对象先调用 `toString()` 再按字符串解析；
- `null` 在严格解析中抛 `NumberFormatException`，在带默认值方法中返回默认值，在 `OrNull` 方法中返回 `null`。

### 宽松转换

| 类型 | 方法 | `Number` 输入的转换语义 |
|---|---|---|
| `Byte` | `toByte(Object)` | `byteValue()` |
| `Short` | `toShort(Object)` | `shortValue()` |
| `Integer` | `toInt(Object)` | `intValue()` |
| `Long` | `toLong(Object)` | `longValue()` |
| `Float` | `toFloat(Object)` | `floatValue()` |
| `Double` | `toDouble(Object)` | `doubleValue()` |
| `BigInteger` | `toBigInteger(Object)` | 小数向零截断 |
| `BigDecimal` | `toBigDecimal(Object)` | 小数精确保留；`NaN` / `Infinity` 返回 `null` |

```java
NumberParse.toByte(1.5d);              // 1，截断小数
NumberParse.toByte(300);               // 44，按 byte 回绕
NumberParse.toShort(32768);            // -32768，按 short 回绕
NumberParse.toInt("1.5");              // 1，字符串按 BigDecimal 转换
NumberParse.toInt("abc");              // null
NumberParse.toBigInteger(1.5d);        // 1，向零截断
NumberParse.toBigDecimal(0.1f);        // 0.1
```

宽松转换规则：

- `toXxx` 不抛 `NumberFormatException`，`null`、空白字符串或无法识别的输入返回 `null`；
- `Number` 输入直接使用对应包装类的 `xxxValue()`，因此小数会向零截断，定长整型溢出会回绕；
- 其他对象先转字符串，整型目标按 `BigDecimal` 解析后转换，`Float` / `Double` 按 `Float.parseFloat` / `Double.parseDouble` 规则解析；
- `toBigDecimal` 对 `Float` / `Double` 使用十进制字符串构造，避免二进制浮点误差；`NaN` / `Infinity` 返回 `null`。

## ReflectUtils 反射工具

`ReflectUtils` 封装字段读写、方法调用和构造实例，支持私有成员、父类成员、重载方法和变长参数。

```java
User user = new User("张三", 18);

Object name = ReflectUtils.getFieldValue(user, "name");
ReflectUtils.setFieldValue(user, "name", "李四");

String greet = (String) ReflectUtils.invokeMethod(user, "greet", "Hello");
int max = (int) ReflectUtils.invokeStaticMethod(Math.class, "max", 1, 2);
User copy = ReflectUtils.newInstance(User.class, "王五", 20);
```

| 方法 | 说明 |
|---|---|
| `getFieldValue(Object, String)` / `setFieldValue(Object, String, Object)` | 读写实例字段，支持私有字段和父类字段 |
| `getStaticFieldValue(Class, String)` / `setStaticFieldValue(Class, String, Object)` | 读写静态字段 |
| `invokeMethod(Object, String, Object...)` | 调用实例方法，自动匹配重载和变长参数 |
| `invokeStaticMethod(Class, String, Object...)` | 调用静态方法 |
| `newInstance(Class, Object...)` | 调用构造方法创建实例，支持私有构造方法 |
| `getField` / `getMethod` / `getConstructor` | 按名称和参数类型查找成员 |
| `makeAccessible(AccessibleObject)` | 尝试开启反射访问，返回是否成功 |

### JDK 版本适配

- JDK 8：使用 `setAccessible(true)`；
- JDK 9+：使用 `trySetAccessible()`，遵守模块访问控制；
- 目标包未对当前模块开放时，`makeAccessible` 返回 `false`，字段或方法操作抛出带说明的 `IllegalStateException`；
- 工具不会使用 `Unsafe` 强行绕过模块限制。确实需要访问 JDK 内部类时，应由使用方通过 `--add-opens` 显式授权，或改用目标类的公开 API。

## LambdaUtils 方法名/字段名提取

通过可序列化的方法引用读取真实方法名，并按 JavaBean 命名规则推导字段名。

```java
LambdaUtils.getMethodName(User::getName);      // getName
LambdaUtils.getMethodName(user::getName);      // getName
LambdaUtils.getMethodName(User::setName);      // setName

LambdaUtils.getFieldName(User::getName);       // name
LambdaUtils.getFieldName(user::isActive);      // active
LambdaUtils.getFieldName(User::setName);       // name
LambdaUtils.getFieldName(User::getURL);        // URL
```

| 方法 | 说明 |
|---|---|
| `getMethodName(NoArg)` | 无参数方法引用，如 `user::getName` |
| `getMethodName(OneArg<T>)` | 单参数方法引用，如 `User::getName` |
| `getMethodName(TwoArg<T, U>)` | 双参数方法引用，如 `User::setName` |
| `getFieldName(NoArg)` | 从无参数 getter 推导字段名 |
| `getFieldName(OneArg<T>)` | 从单参数 getter / setter 推导字段名 |
| `getFieldName(TwoArg<T, U>)` | 从双参数 setter 推导字段名 |

`getFieldName` 会去掉 `get`、`is`、`set` 前缀并做首字母小写；没有这些前缀时按 record / fluent 风格原样返回。`getURL` 这类前两个字母大写的名称会保持 `URL`。

> 只支持方法引用，不支持 `() -> user.getName()` 这类 lambda 代码块。代码块会生成 `lambda$...` 合成方法，无法可靠还原真实方法名。

## ProgressBar 控制台进度条

把任务进度输出到控制台或日志，默认样式为实心方块、宽度 30、显示百分比：

```java
ProgressBar bar = ProgressBar.of(100);
for (int i = 0; i < 100; i++) {
    // 处理任务
    bar.advance().print();      // \r 覆盖当前行，不换行
}
bar.finish();                   // 补满进度并换行
```

- `advance()` / `advance(long delta)`：增加进度，超过总量时按总量处理
- `setCurrent(long current)`：直接设置进度，同样会做上限保护
- `render()`：只返回文本，不输出
- `print()` / `println()`：原地刷新 / 输出并换行
- `finish()`：进度置为总量并换行

```java
ProgressBar bar = ProgressBar.of(10);
bar.setCurrent(5).render();     // [███████████████░░░░░░░░░░░░░░░] 50%
```

### 内置样式 ProgressBarStyle

以宽度 10、进度 50% 为例：

| 样式 | 已完成 | 未完成 | 示例 |
|---|---|---|---|
| `BLOCK` | `█` | `░` | `[█████░░░░░] 50%` |
| `SHADE` | `▓` | `▒` | `[▓▓▓▓▓▒▒▒▒▒] 50%` |
| `ASCII` | `#` | `-` | `[#####-----] 50%` |
| `ARROW` | `=` | `-` | `[====>-----] 50%` |
| `SQUARE` | `■` | `□` | `[■■■■■□□□□□] 50%` |
| `DOT` | `●` | `○` | `[●●●●●○○○○○] 50%` |
| `STAR` | `★` | `☆` | `[★★★★★☆☆☆☆☆] 50%` |
| `LINE` | `━` | `─` | `━━━━━───── 50%` |
| `PERCENT` | - | - | `50%` |

样式通过构造参数或 `setStyle` 指定，默认 `BLOCK`：

```java
ProgressBar bar = ProgressBar.of(100, ProgressBarStyle.ARROW);
bar.setStyle(ProgressBarStyle.DOT);   // 运行时切换
```

`ARROW` 的 `>` 会占用已完成部分的最后一格；进度为 0 或 100% 时不显示箭头。

### 自定义样式

所有样式项都可以链式覆盖，未设置的项沿用当前样式：

```java
ProgressBar bar = ProgressBar.of(100)
        .setWidth(10)
        .setCompleteChar("★")
        .setIncompleteChar("☆")
        .setHeadChar(">")
        .setLeftBracket("|")
        .setRightBracket("|")
        .setShowPercent(false)
        .setShowCount(true)
        .setSuffix("处理中");

bar.setCurrent(50).render();    // |★★★★>☆☆☆☆☆| (50/100) 处理中
```

### 进度钩子

`onChange` 注册回调，进度值变化时会收到 `ProgressEvent`：

```java
ProgressBar bar = ProgressBar.of(100);
bar.onChange(event -> {
    log.info("{}", event.getText());                    // 渲染后的进度条文本
    progressBarComponent.setValue(event.getPercent());  // 同步到界面
});
```

`ProgressEvent` 提供 `getCurrent()`、`getTotal()`、`getRemaining()`、`getPercent()`、`getText()` 与 `isComplete()`。
只有进度值真正变化时才回调；`onChange(null)` 可取消钩子。

### 快捷工具类 ProgressBarUtils

一次性输出无需创建实例，静态门面默认使用 `BLOCK` 样式、宽度 30：

```java
ProgressBarUtils.render(5, 10);                          // [███████████████░░░░░░░░░░░░░░░] 50%
ProgressBarUtils.render(5, 10, ProgressBarStyle.ASCII);  // [###############---------------] 50%
ProgressBarUtils.print(5, 10);                           // 原地输出，不换行
ProgressBarUtils.println(5, 10);                         // 输出并换行

ProgressBar bar = ProgressBarUtils.track(10, ProgressBarStyle.DOT);
```

需要自定义样式、钩子或输出流时，用 `track` 拿到 `ProgressBar` 实例再配置。
`ProgressBar` 的更新、渲染、输出方法均为同步方法，同一个实例可在多线程中共享；输出先后顺序取决于调用顺序。

## MapUtils Map 工具

```java
// key、value 成对构建 Map（个数为奇数抛 IllegalArgumentException）
Map<Object, Object> map = MapUtils.mapOf("name", "zhang", "age", 18);

// 键值统一转换
Map<String, String> result = MapUtils.convert(map, String::valueOf, String::valueOf);
```

## LibreOfficeClient 文档转换

把 Word / Excel / 文本等文档转成 PDF 或其他格式，直接写入 `OutputStream`。使用方不需要引入任何 LibreOffice 的 Java 依赖，只要机器上装了 LibreOffice。

### 为什么走命令行而不是 UNO

| 方案 | 结果 |
|---|---|
| UNO（`loadComponentFromURL`） | 打开 pptx / Impress 会阻塞不回包，服务端线程被占住，后续请求一起挂；桥接线程又不是守护线程，`main` 返回后 JVM 不退出 |
| CLI（`soffice --headless --convert-to`） | 同样的 pptx 转换正常完成；进程隔离，超时可直接杀掉，不会污染宿主 JVM |

所以本库统一走 CLI：每次转换启动一个独立进程，转换完进程即退出。

### 安装 LibreOffice

#### Windows

1. 从官网下载安装包：<https://www.libreoffice.org/download/download-libreoffice/>
2. 双击 msi 按默认选项安装，默认路径为 `C:\Program Files\LibreOffice\program\soffice.exe`
3. 验证：

```powershell
& "C:\Program Files\LibreOffice\program\soffice.exe" --version
```

客户端已内置以下查找顺序，通常装完即可直接用，不用配置：

1. `builder().executable(...)` 显式指定
2. JVM 参数 `-Dlibreoffice.executable=...`
3. 环境变量 `LIBREOFFICE_HOME`（LibreOffice 安装根目录）或 `SOFFICE_PATH`（直接指向 soffice）
4. `PATH` 中的 `soffice`
5. 常见安装目录：`C:\Program Files\LibreOffice\program`、`C:\Program Files (x86)\...`、`%LOCALAPPDATA%\Programs\LibreOffice\program`

便携版（解压版）没有注册到系统，用 `SOFFICE_PATH` 或 `builder().executable(...)` 指到解压目录下的 `program\soffice.exe` 即可。

#### Linux

Debian / Ubuntu：

```bash
sudo apt-get update
# 只做 Word 转 PDF 装 writer 就够；还要转 Excel / PPT 再加 calc、impress
sudo apt-get install -y libreoffice-writer libreoffice-calc libreoffice-impress

# 中文字体，缺少时 PDF 里的中文会变成方块
sudo apt-get install -y fonts-noto-cjk fonts-wqy-zenhei
```

CentOS / RHEL / Rocky / AlmaLinux：

```bash
sudo dnf install -y libreoffice libreoffice-headless libreoffice-writer libreoffice-calc
sudo dnf install -y google-noto-sans-cjk-fonts wqy-zenhei-fonts

# CentOS 7 等老版本把 headless 拆成单独的包
sudo yum install -y libreoffice libreoffice-headless libreoffice-writer
```

安装后验证：

```bash
which soffice
soffice --version
soffice --headless --convert-to pdf --outdir /tmp /tmp/test.docx
```

Docker 镜像里建议只装需要的组件，体积能小很多：

```dockerfile
RUN apt-get update && apt-get install -y --no-install-recommends \
        libreoffice-writer fonts-noto-cjk \
    && rm -rf /var/lib/apt/lists/*
```

以服务账号（非 root、无 HOME）运行时，本库会通过 `-env:UserInstallation=file:///...` 指定独立的用户配置目录，不依赖 `HOME`；但临时目录必须可写。

### 基础用法

```java
// 自动查找本机 soffice
LibreOfficeClient client = LibreOfficeClient.create();

// 文件 → 输出流
try (OutputStream out = Files.newOutputStream(Paths.get("report.pdf"))) {
    client.convertToPdf(new File("report.docx"), out);
}

// 文件 → 文件
client.convertToPdf(Paths.get("report.docx"), Paths.get("report.pdf"));

// 内存 → 内存
byte[] pdf = client.convertToPdf(docxBytes, "report.docx");

client.close();   // 清理临时目录
```

完整的可运行示例见 `com.github.zhangfuxing.office.libreoffice.LibreOfficeClientExample`，命令行直接跑：

```bash
java -cp common-utils.jar com.github.zhangfuxing.office.libreoffice.LibreOfficeClientExample report.docx report.pdf
```

`fileName` 必须带扩展名，LibreOffice 靠扩展名选择导入过滤器。临时文件内部会重命名为 ASCII 名称，所以中文文件名不会引发编码问题。

### 转换其他格式

```java
// Word 转 doc/docx/rtf 这类同模块格式
client.convert(docxBytes, "report.docx", "doc", outputStream);

// CSV 转 PDF（CSV 的导入参数已内置）
client.convert(Paths.get("data.csv"), "pdf", Paths.get("data.pdf"));

// 用内置导出格式，不用记过滤器名
client.convert(docxBytes, "report.docx", LibreOfficeExportFormat.DOC, outputStream);

// 表格转 HTML，浏览器直接打开，适合宽表预览
client.convert(Paths.get("data.xlsx"), LibreOfficeExportFormat.HTML, Paths.get("data.html"));
```

**目标格式必须和源文档同模块**。LibreOffice 的导出过滤器绑在模块上，跨模块没有对应过滤器：

| 源文档 | 可以导出 | 不能导出 |
|---|---|---|
| doc / docx / odt / rtf / txt | doc、docx、odt、rtf、txt、html、pdf | xls、xlsx、ppt、pptx |
| xls / xlsx / ods / csv | xls、xlsx、ods、html、pdf | doc、docx、ppt、pptx |
| ppt / pptx / odp | ppt、pptx、odp、pdf | doc、docx、xls、xlsx |
| pdf（按 Draw 图形文档打开） | pdf | doc、docx、xls、xlsx、ppt、pptx |

两个典型误区：

- **PDF 转 Word 做不到**。PDF 进 LibreOffice 是 Draw 文档，每页都是图形对象，没有 Writer 的导出过滤器；要转 Word 只能靠 OCR 或专业转换工具（Aspose、Adobe 等），本库不做。
- **xlsx 转 docx 做不到**。Calc 里没有 `MS Word 2007 XML`，强行指定只会得到 `Error Area:Io Class:Write Code:16`。

这类请求会在启动 soffice 之前被拦下，抛 `IllegalArgumentException`，消息里写清源模块和它可用的格式：

```
不能把 data.xlsx（Calc 电子表格）导出为 DOCX（Word 2007+ 文档）：
LibreOffice 的导出过滤器与打开文档的模块绑定，只能同模块内互转或导出 PDF / HTML。
该模块可导出：PDF、HTML、XLS、XLSX、ODS。
```

所以 `convert(...)` 的定位是「同模块换版本 / 换容器 / 转 PDF 或 HTML」，不是「任意格式互转」。

### 内置导出格式 LibreOfficeExportFormat

`--convert-to` 除了扩展名，还可以带导出过滤器，用来锁定具体版本或变体。常用的已固化成枚举：

| 枚举 | `--convert-to` 取值 | 说明 | 可用的源文档 |
|---|---|---|---|
| `PDF` | `pdf` | 不指定过滤器，由文档类型决定 | 全部模块 |
| `HTML` | `html` | HTML 网页，UTF-8 | Writer、Calc |
| `DOC` | `doc:MS Word 97` | Word 97-2003 | Writer |
| `DOCX` | `docx:MS Word 2007 XML` | Word 2007+ | Writer |
| `XLS` | `xls:MS Excel 97` | Excel 97-2003 | Calc |
| `XLSX` | `xlsx:Calc MS Excel 2007 XML` | Excel 2007+ | Calc |
| `PPT` | `ppt:MS PowerPoint 97` | PowerPoint 97-2003 | Impress |
| `PPTX` | `pptx:Impress MS PowerPoint 2007 XML` | PowerPoint 2007+ | Impress |
| `ODT` | `odt:writer8` | OpenDocument 文本 | Writer |
| `ODS` | `ods:calc8` | OpenDocument 表格 | Calc |
| `ODP` | `odp:impress8` | OpenDocument 演示 | Impress |
| `RTF` | `rtf:Rich Text Format` | RTF | Writer |
| `TXT` | `txt:Text (encoded):UTF8` | 纯文本，UTF-8 | Writer |

```java
client.convert(docxBytes, "report.docx", LibreOfficeExportFormat.DOCX, outputStream);
client.convert(xlsxBytes, "data.xlsx", LibreOfficeExportFormat.PDF, outputStream);
client.convert(xlsxBytes, "data.xlsx", LibreOfficeExportFormat.HTML, outputStream);
```

模块归属也可以自己查：`LibreOfficeDocumentType.ofFileName("data.xlsx")` 得到 `CALC`，`CALC.supportedFormats()` 得到 `PDF、HTML、XLS、XLSX、ODS`。

几个容易踩的点：

- **PDF 不要写死过滤器**。`writer_pdf_Export` 只适用于 Writer，`calc_pdf_Export` 只适用于 Calc，`impress_pdf_Export` 只适用于 Impress。写死以后拿 xlsx 转 PDF 会直接失败，所以枚举里的 `PDF` 只给 `pdf`，让 LibreOffice 自己选。
- **HTML 同理**。Writer 用 `HTML (StarWriter)`、Calc 用 `HTML (StarCalc)`，所以 `HTML` 枚举同样只写 `html`，由 LibreOffice 按文档类型选过滤器，Writer 和 Calc 都能用。
- **Impress 的 HTML 不在枚举内**：它用的是 `impress_html_Export`，通用写法选不中，需要时自己传字符串 `html:impress_html_Export`。
- **Writer 转 HTML 会拆图片**：图片另存为同目录的 `<文件名>_html_*.png`，客户端只取 HTML 本体，图片会缺失；表格类文档（xlsx/csv）不受影响。
- **跨模块不校验扩展名之外的线索**：模块按源文件扩展名判断，扩展名识别不出时（自定义后缀）不拦截，交给 LibreOffice 自己报错。
- 上面这些过滤器名都在 LibreOffice 25.8 上实测过，产物文件头校验通过（doc 是 OLE2 复合文档、docx/xlsx/pptx 是 zip、rtf 以 `{\rtf` 开头、pdf 以 `%PDF` 开头）。

### 内置导入过滤器 LibreOfficeInputFilter

`--infilter` 的取值是一串带数字的过滤器参数，手写容易错位。常用的已固化成枚举：

| 枚举 | 扩展名 | 过滤器取值 | 说明 |
|---|---|---|---|
| `CSV` | csv | `Text - txt - csv (StarCalc):44,34,76,1` | 逗号分隔，双引号包裹，UTF-8 |
| `CSV_SEMICOLON` | csv | `Text - txt - csv (StarCalc):59,34,76,1` | 分号分隔，欧洲区域 Excel 导出的 csv 常见 |
| `TSV` | tsv | `Text - txt - csv (StarCalc):9,34,76,1` | 制表符分隔 |

参数含义（以 CSV 为例）：`44` 字段分隔符（逗号）、`34` 文本分隔符（双引号）、`76` 字符集（UTF-8）、`1` 从第 1 行开始读取。

客户端默认启用 `CSV` 与 `TSV`，碰到分号分隔的 csv 这样切换：

```java
LibreOfficeClient client = LibreOfficeClient.builder()
        .inputFilter(LibreOfficeInputFilter.CSV_SEMICOLON)
        .build();

// 一次启用多个
LibreOfficeClient multiple = LibreOfficeClient.builder()
        .inputFilters(LibreOfficeInputFilter.CSV, LibreOfficeInputFilter.TSV)
        .build();
```

内置枚举覆盖不到的格式，仍然用字符串重载自定义：

```java
LibreOfficeClient.builder().inputFilter("txt", "Text (encoded):UTF8").build();
```

| 方法 | 说明 |
|---|---|
| `convertToPdf(byte[], String)` | 转 PDF，返回字节数组（结果完整读入内存） |
| `convertToPdf(byte[], String, OutputStream)` | 转 PDF 写入流 |
| `convertToPdf(InputStream, String, OutputStream)` | 流 → 流，不关闭任何流，输入流式落盘 |
| `convertToPdf(File, OutputStream)` / `convertToPdf(Path, OutputStream)` | 文件 → 流，全程流式 |
| `convertToPdf(File, File)` / `convertToPdf(Path, Path)` | 文件 → 文件，自动建父目录，全程流式 |
| `convert(byte[], String, String, OutputStream)` | 转任意格式写入流 |
| `convert(byte[], String, LibreOfficeExportFormat, OutputStream)` | 用内置导出格式写入流 |
| `convert(Path, String, OutputStream)` / `convert(Path, String, Path)` | 文件转任意格式，全程流式 |
| `convert(Path, LibreOfficeExportFormat, OutputStream)` / `(Path, LibreOfficeExportFormat, Path)` | 文件转内置格式，全程流式 |
| `isAvailable()` | 本机是否找到可用的 soffice |
| `getQueueCapacity()` / `getPendingConversions()` | 队列上限与当前在途任务数，可打进监控 |

### 大文件与内存占用

- `File` / `Path` / `InputStream` 入参的方法：输入按 8 KB 缓冲复制到临时文件，转换结果直接从临时文件流式写出，**堆内存恒定，不随文档大小增长**
- `byte[]` 入参或返回 `byte[]` 的方法：文档本身就在内存里，无法避免；几百 MB 的文档请改用流式方法
- 转换期间临时目录会保留一份输入副本和输出文件，磁盘需预留约 2 倍文档大小的空间
- 转换日志也只读取前 4 KB，异常时不会因为日志过大再吃一次内存

### 多文档合并（可选）

`MergeableLibreOfficeClient` 用装饰器模式实现：它不重复实现转换，所有转换方法直接委托给被装饰的 `LibreOfficeClient`，只在外面加一层「多个文档合成一个 PDF」的能力。不需要合并的场景继续用 `LibreOfficeClient`，一行代码都不用改。

合并走的是「各自转 PDF，再用 PDFBox 拼页」的路线，因此 docx、xlsx、pptx、txt、图片导出的 PDF 可以混着合，不依赖 UNO（也就不会踩 Impress 卡死那个坑）。

先引入 PDFBox（可选依赖，本库不会替你传递）：

```xml
<dependency>
    <groupId>org.apache.pdfbox</groupId>
    <artifactId>pdfbox</artifactId>
    <version>3.0.6</version>
</dependency>
```

用法：

```java
// 方式一：包装已有的客户端，原有配置全部复用
try (MergeableLibreOfficeClient client = new MergeableLibreOfficeClient(LibreOfficeClient.create())) {

    // 按顺序合并：非 PDF 先转 PDF，已是 PDF 的直接拼
    client.mergeToPdf(List.of(
            Paths.get("合同.docx"),
            Paths.get("报价单.xlsx"),
            Paths.get("营业执照.pdf")
    ), Paths.get("投标文件.pdf"));

    // 也可以直接写进响应流，适合 Web 下载
    client.mergeToPdf(List.of(Paths.get("a.docx"), Paths.get("b.docx")), response.getOutputStream());
}

// 方式二：快捷创建，内部自己 new LibreOfficeClient
MergeableLibreOfficeClient client = MergeableLibreOfficeClient.create();
```

| 方法 | 说明 |
|---|---|
| `mergeToPdf(List<Path>, Path)` | 合并到文件，自动建父目录，中途失败不会写坏原文件 |
| `mergeToPdf(List<Path>, OutputStream)` | 合并后写入流，不关闭流 |
| `mergeToPdf(List<Path>)` | 返回 `byte[]`，结果整体在内存，超大文档别用 |
| `getDelegate()` | 拿到被装饰的客户端，需要单独转换时用 |

- **顺序即页序**：列表顺序就是合并后 PDF 的页面顺序
- **临时文件**：非 PDF 输入会转成临时 PDF，合并完成后统一清理；已经是 `.pdf` 的输入不复制、不转换，直接参与合并
- **只做页面拼接**：各文档的页眉页脚、页码保持原样，不会自动连续编号；A4 与 Letter 混排时每页尺寸各自保留
- **大文件**：PDFBox 使用临时文件方式的流缓存（`IOUtils.createTempFileOnlyStreamCache()`），不把整个 PDF 读进堆内存；磁盘需预留约「各文档转 PDF 后体积之和」的空间
- **并发**：合并本身是单线程的 PDFBox 操作；转换阶段仍受 `LibreOfficeClient` 的 `maxConcurrency` 限制（合并方法内部是串行转换）

### 转换进度与回调

LibreOffice 的 `--convert-to` **没有百分比可读**：进程启动后就不再输出任何东西，直到转换结束。想做“真实百分比”只有 UNO 的 `XStatusIndicator` 一条路，但 UNO 在 pptx 上会卡死（见上文），本库不接。

所以这里提供的是「阶段 + 每秒心跳」，至少能区分“在跑”和“卡死”：

| 阶段 | 含义 |
|---|---|
| `QUEUED` | 已受理，等转换槽位（`maxConcurrency` 满了会停在这里） |
| `PREPARING` | 拿到槽位，正在把输入写到临时文件 |
| `CONVERTING` | soffice 进程已启动，之后每秒一次心跳，带已耗时 |
| `COMPLETED` | 转换完成，输出已就绪 |
| `FAILED` | 失败，`event.getError()` 里是原因 |

```java
LibreOfficeClient client = LibreOfficeClient.builder()
        .progressListener(event -> {
            switch (event.getStage()) {
                case CONVERTING -> log.info("转换中 {} 已耗时 {} ms", event.getFileName(), event.getElapsed().toMillis());
                case COMPLETED -> log.info("完成 {}，耗时 {} ms", event.getFileName(), event.getElapsed().toMillis());
                case FAILED -> log.warn("失败 {}：{}", event.getFileName(), event.getError().getMessage());
                default -> { }
            }
        })
        .build();
```

命令行程序可以直接用现成的控制台实现，转换期间单行覆盖刷新：

```java
LibreOfficeClient client = LibreOfficeClient.builder()
        .progressListener(LibreOfficeProgressListener.console())
        .build();
```

实际输出（2.3 MB docx 转 PDF，约 6 秒）：

```
[libreoffice] 已受理，等待转换槽位 sample.docx -> pdf，已耗时 0 ms
[libreoffice] 准备输入文件 sample.docx -> pdf，已耗时 9 ms
[libreoffice] 转换中 sample.docx -> pdf，已耗时 2300 ms，输入 2399827 字节，超时 120 s
[libreoffice] 转换中 sample.docx -> pdf，已耗时 3321 ms，输入 2399827 字节，超时 120 s
[libreoffice] 转换完成 sample.docx -> pdf，已耗时 6075 ms，输入 2399827 字节
```

批量转换要“第几个/共几个”时，按文件名计数即可（每次转换都会带 `fileName`）：

```java
AtomicInteger done = new AtomicInteger();
List<Path> files = List.of(...);
LibreOfficeClient client = LibreOfficeClient.builder()
        .progressListener(event -> {
            if (event.getStage() == LibreOfficeProgressEvent.Stage.COMPLETED) {
                log.info("进度 {}/{}：{}", done.incrementAndGet(), files.size(), event.getFileName());
            }
        })
        .build();
for (Path file : files) {
    client.convertToPdf(file, outDir.resolve(nameOf(file) + ".pdf"));
}
```

几点说明：

- 心跳固定 1 秒一次，耗时包含进程启动和退出后等待输出落盘的时间
- 监听器抛出的异常会被吞掉，不会让转换失败
- `maxConcurrency > 1` 时回调可能并发触发，需要自己保证线程安全
- 合并客户端的转换阶段会照常触发这些事件，PDFBox 合并本身没有回调（通常只有几十毫秒）

### 并发与排队

一个 soffice 进程同一时刻只处理一个转换，所以并发靠“多进程”：`maxConcurrency` 是同时运行的进程数，默认 1。

超出并发槽位的任务会在客户端里排队等待。排队长度默认**不限制**，这适合后台批处理；但 Web 接口里无限排队很危险——请求会一直挂着，最后只能等超时。需要快速失败时配置 `queueCapacity`：

```java
LibreOfficeClient client = LibreOfficeClient.builder()
        .maxConcurrency(2)      // 同时跑 2 个 soffice
        .queueCapacity(4)       // 最多再排 4 个，超了立即抛异常
        .build();
```

- 在途任务 = 正在转换 + 等待槽位，上限是 `maxConcurrency + queueCapacity`
- `queueCapacity = -1`（默认）：不限制，来多少排多少
- `queueCapacity = 0`：不允许排队，并发槽位占满就立即拒绝
- `queueCapacity > 0`：允许排队这么多个

超限时抛 `LibreOfficeQueueFullException`（继承 `LibreOfficeException`），消息里带真实数字：

```
转换队列已满：在途任务已达上限 3（并发 2 + 等待队列 1），当前在途 3。
请稍后重试、调大 queueCapacity，或在上游限制提交并发。
```

Web 场景建议捕获它返回 503 或限流提示，不要当成 500。另外两个运行期指标可以直接打到监控里：

```java
client.getQueueCapacity();      // -1 表示不限制
client.getPendingConversions(); // 当前在途任务数
```

`maxConcurrency` 不是越大越好：每个进程占几百 MB 内存（实测 2.3 MB 的 docx 约 280 MB），经验值是 `min(CPU 核数 / 2, 可用内存 MB / 400)`。4C8G 用 2–4，8C16G 用 4–6。

### 转换结果缓存

配置 `cacheDirectory` 后启用缓存。相同的转换任务第二次直接复用上次的产物，**不启动 soffice、不占并发槽位，连 LibreOffice 是否安装都不检查**：

```java
LibreOfficeClient client = LibreOfficeClient.builder()
        .cacheDirectory(Paths.get("D:/cache/libreoffice"))
        .build();

client.convertToPdf(docx, pdf1);   // 转一次，写入缓存
client.convertToPdf(docx, pdf2);   // 命中缓存，毫秒级返回
```

缓存只对 `Path` 入参生效。`byte[]`、`InputStream` 这类没有稳定文件身份，传 `CacheMode.BYPASS` 处理，不读也不写。

**什么算“相同任务”**：源文件身份 + 源扩展名 + 目标格式（含过滤器）+ 导入过滤器参数 + LibreOffice 可执行文件指纹 + 缓存布局版本，全部进 SHA-256。升级 LibreOffice 后指纹变化，旧缓存自动失效。

源文件身份有三种算法：

| `cacheStrategy` | 判断依据 | 适用 |
|---|---|---|
| `CONTENT` | 文件内容 SHA-256 | 文件会被改名、搬目录，但内容不变 |
| `PATH` | 绝对路径 + 大小 + 修改时间 | 大文件、不想每次算哈希 |
| `AUTO`（默认） | 小于阈值用 `CONTENT`，超过用 `PATH` | 兼顾正确性和开销 |

`AUTO` 的阈值由 `cacheHashThreshold` 控制，默认 64MB。

**跳过缓存**：`convert` / `convertToPdf` 的 `Path` 重载都有带 `CacheMode` 的版本。

| `CacheMode` | 行为 |
|---|---|
| `USE`（默认） | 命中直接读，未命中转换并回填 |
| `REFRESH` | 跳过读取，强制重转并用新结果覆盖缓存 |
| `BYPASS` | 这次既不读也不写 |

```java
client.convertToPdf(docx, pdf, CacheMode.REFRESH);   // 源文件变了，强制刷新
client.convertToPdf(docx, pdf, CacheMode.BYPASS);    // 一次性转换，不碰缓存
```

**空闲清理**：默认**关闭**，显式开启后才生效。开了之后由守护线程按周期扫描，超过 `cacheMaxIdle` 没被使用（命中会刷新最后使用时间）的条目被删除：

```java
LibreOfficeClient client = LibreOfficeClient.builder()
        .cacheDirectory(Paths.get("D:/cache/libreoffice"))
        .cacheCleanupEnabled(true)                        // 必须显式开启
        .cacheMaxIdle(Duration.ofDays(30))                // 30 天没用就删
        .cacheCleanupInterval(Duration.ofHours(1))        // 每小时扫一次
        .build();
```

清理线程是守护线程，`close()` 里会 shutdown，不会拖住 JVM 退出。也可以手动触发：

```java
client.cleanExpiredCache();   // 立即清理一次，返回删除条目数
client.clearCache();          // 清空全部缓存
```

**运行指标**（`LongAdder`，可接到监控）：

```java
client.isCacheEnabled();
client.getCacheDirectory();
client.getCacheHits();       // 命中
client.getCacheMisses();     // 未命中
client.getCacheWrites();     // 写入
client.getCacheEvictions();  // 清理删除
client.getCacheFailures();   // 缓存读写失败，不影响转换本身
```

几点说明：

- 目录结构 `<cacheDir>/v1/<key 前两位>/<key>/`，里面有 `output.<扩展名>` 和 `entry.properties`；元数据最后写，作为提交标记，缺了或坏了就当未命中
- 写入先落临时文件再原子 move，跨卷不支持原子 move 时退化为普通替换
- 同一 JVM 内同 key 由客户端加锁串行化；跨进程最坏情况是重复转换一次，结果一致
- 缓存文件读失败（被清理、权限变化）自动降级为正常转换，不让缓存成为故障点
- 命中时进度事件只发一条 `COMPLETED`，`event.isFromCache()` 为 `true`，`describe()` 末尾带“命中缓存”

### 自定义客户端

```java
LibreOfficeClient client = LibreOfficeClient.builder()
        .executable("D:/LibreOffice/program/soffice.exe")   // 不填则自动查找
        .timeout(Duration.ofSeconds(90))                   // 单次转换超时，默认 2 分钟
        .maxConcurrency(2)                                 // 同时运行的转换进程数，默认 1
        .queueCapacity(4)                                  // 等待队列长度，默认 -1 不限制
        .tempDirectory(Paths.get("D:/temp/libreoffice"))    // 临时目录，默认系统临时目录
        .inputFilter("txt", "Text (encoded):UTF8")         // 覆盖某类扩展名的导入过滤器
        .build();
```

`maxConcurrency` 不是越大越好：一个 soffice 进程同一时刻只处理一个转换，本库靠“多进程 + 每个进程独立用户配置目录”实现并发，进程本身要占几百 MB 内存，按机器规格设置。

### Spring Boot 用法

引入 common-utils 后自动装配，直接注入即可：

```java
@Service
public class ReportService {

    private final LibreOfficeClient client;

    public ReportService(LibreOfficeClient client) {
        this.client = client;
    }

    public void export(File docx, OutputStream out) {
        client.convertToPdf(docx, out);
    }
}
```

配置项（`application.yml`），前缀是 `libreoffice.config`：

```yaml
libreoffice:
  config:
    enabled: true                 # 关闭自动配置设为 false
    executable: /usr/bin/soffice  # 不填则自动查找
    timeout: 2m                   # 单次转换超时
    max-concurrency: 2            # 并发转换进程数
    queue-capacity: -1            # 等待队列上限，-1 不限制，0 不排队
    temp-directory: /data/tmp     # 临时目录，需可写
    merge-enabled: false          # 开启后额外注册可合并的客户端，需 classpath 有 PDFBox
    cache-directory: /data/cache  # 缓存根目录，不配则不启用缓存
    cache-strategy: auto          # content / path / auto
    cache-hash-threshold: 64MB    # auto 策略下超过此大小改用路径
    cache-ttl: 7d                 # 缓存有效期，不配则不过期
    cache-cleanup-enabled: true   # 空闲清理开关，默认 false
    cache-max-idle: 30d           # 空闲多久算过期
    cache-cleanup-interval: 1h    # 清理扫描周期
```

| 配置项 | 默认值 | 说明 |
|---|---|---|
| `libreoffice.config.enabled` | `true` | 是否启用自动配置 |
| `libreoffice.config.executable` | 自动查找 | soffice 可执行文件路径 |
| `libreoffice.config.timeout` | `2m` | 单次转换超时，支持 `30s` / `2m` 写法 |
| `libreoffice.config.max-concurrency` | `1` | 同时运行的最大转换进程数 |
| `libreoffice.config.queue-capacity` | `-1` | 等待队列上限，-1 不限制，0 表示不排队 |
| `libreoffice.config.temp-directory` | 系统临时目录 | 转换用的临时根目录 |
| `libreoffice.config.merge-enabled` | `false` | 是否注册 `MergeableLibreOfficeClient`，需要 PDFBox |
| `libreoffice.config.cache-directory` | 空 | 缓存根目录，为空不启用缓存 |
| `libreoffice.config.cache-strategy` | `auto` | 源文件身份算法：`content` / `path` / `auto` |
| `libreoffice.config.cache-hash-threshold` | `64MB` | `auto` 下按内容哈希的最大文件大小 |
| `libreoffice.config.cache-ttl` | 空 | 缓存有效期，为空不过期 |
| `libreoffice.config.cache-cleanup-enabled` | `false` | 是否开启空闲缓存自动清理 |
| `libreoffice.config.cache-max-idle` | `30d` | 空闲多久算过期，仅开启清理后生效 |
| `libreoffice.config.cache-cleanup-interval` | `1h` | 清理扫描周期，仅开启清理后生效 |

需要合并能力时打开开关，直接注入即可：

```yaml
libreoffice:
  config:
    merge-enabled: true
```

```java
@Service
public class BidService {

    private final MergeableLibreOfficeClient client;

    public BidService(MergeableLibreOfficeClient client) {
        this.client = client;
    }

    public void merge(List<Path> documents, OutputStream out) {
        client.mergeToPdf(documents, out);
    }
}
```

- 合并 Bean 只在 `merge-enabled=true` 且 classpath 存在 `org.apache.pdfbox.pdmodel.PDDocument` 时才注册；缺 PDFBox 时不会报错，只是没有这个 Bean
- 合并 Bean 是包在核心 `LibreOfficeClient` 外面的一层，销毁时不重复关闭底层客户端

- 自动配置类 `LibreOfficeAutoConfiguration` 通过 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 注册；这套注册机制和 `@AutoConfiguration` 注解都是 Spring Boot 2.7.0 引入的，因此 2.7.x 与 3.x 通用，不需要额外的 `spring.factories`
- **版本边界**：支持 Spring Boot 2.7.x 和 3.x。Boot 2.6 及更早没有 `AutoConfiguration.imports` 机制和 `@AutoConfiguration` 注解，不支持；Boot 2.7 应用必须运行在 JDK 17 及以上（本库字节码基线）
- 兼容性通过 Maven profile 实测：`mvn -Pboot27 test` 会用 Spring Boot 2.7.18 重新编译并跑全部用例
- 容器里已有自己的 `LibreOfficeClient` Bean 时不会覆盖（`@ConditionalOnMissingBean`）；需要挂进度回调、改并发策略时，就自己声明这个 Bean
- 开发机没装 LibreOffice 也不影响应用启动，只有真正调用转换时才抛 `LibreOfficeException`，可用 `isAvailable()` 提前判断

### 注意事项

- **并发**：一个 soffice 进程同一时刻只处理一个转换，需要并发就多进程，本库已按此实现；不要把 `maxConcurrency` 设成远超 CPU 的值
- **排队**：默认不限制等待队列，请求会一直等；Web 场景建议配 `queueCapacity`（0 表示不排队），超限抛 `LibreOfficeQueueFullException`，按 503 处理
- **超时**：超时后会强制杀掉进程树（含 soffice 派生的子进程），并把该实例的用户配置目录标记为废弃、下次重建
- **中文乱码**：几乎都是 Linux 服务器缺中文字体，装 `fonts-noto-cjk` 或 `fonts-wqy-zenhei`
- **CSV**：headless 下不给导入参数可能卡在导入向导，本库默认传入 `Text - txt - csv (StarCalc):44,34,76,1`（逗号、双引号、UTF-8、首行起始）；编码或分隔符不同时用 `LibreOfficeInputFilter` 切换
- **Office 格式的导入**：doc / docx / xls / xlsx / ppt / pptx 不需要 `--infilter`，LibreOffice 会按扩展名和文件内容识别；强行指定其他模块的过滤器（例如用 `MS Word 2007 XML` 打开 xlsx）会直接失败
- **大文件**：`File` / `Path` / `InputStream` 入参的方法全程流式落盘，堆内存恒定，几百 MB 的文档也能转；`byte[]` 系列本身就把内容放在内存里，超大文档别用。临时目录需预留约 2 倍文档大小的磁盘空间
- **跨模块转换不支持**：xlsx → docx、pdf → docx、pptx → xlsx 这类请求在 LibreOffice 里没有对应导出过滤器，本库会在启动进程前抛 `IllegalArgumentException` 并列出该模块可用的格式；`convertToPdf` 不受此限制，任何文档都能转 PDF
- **PDF 不是文档**：PDF 在 LibreOffice 里按 Draw 图形文档打开，页面是图形对象，只能再导出 PDF，转 Word / Excel / PPT 需要 OCR 或专业转换工具
- **缓存**：只对 `Path` 入参生效；缓存目录要可写且和临时目录在同一个卷上才能原子提交；升级 LibreOffice 后旧缓存自动失效；空闲清理默认关闭，`cache-cleanup-enabled=true` 才生效
- **不支持**：加密文档、需要宏的转换、需要交互的格式（如带导入向导的纯文本）

## 构建与测试

```bash
mvn test          # 运行单元测试（Spring Boot 3.5.x）
mvn -Pboot27 test # 用 Spring Boot 2.7.x 再验证一遍自动配置兼容性
mvn clean package # 打包
```

## 目录结构

```
src/main/java/com/github/zhangfuxing/
├── number/
│   ├── DataSizeFormat.java    # 数据大小格式化与解析
│   ├── DataSizeUnit.java      # 数据大小单位与换算
│   └── NumberParse.java       # 任意对象转数字类型（严格解析 / 宽松转换）
├── lambda/LambdaUtils.java    # 方法引用提取方法名 / 字段名
├── office/libreoffice/
│   ├── LibreOfficeClient.java       # 文档转 PDF / 其他格式（CLI 调用 soffice）
│   ├── LibreOfficeConverter.java    # 转换能力接口，供装饰器复用
│   ├── MergeableLibreOfficeClient.java # 合并客户端（装饰器，可选 PDFBox）
│   ├── LibreOfficeQueueFullException.java # 转换队列已满（快速失败信号）
│   ├── ConversionQueue.java         # 在途任务计数（并发 + 等待队列上限）
│   ├── ConversionCache.java         # 转换结果缓存（身份、原子写入、空闲清理）
│   ├── CacheMode.java               # 缓存模式：USE / REFRESH / BYPASS
│   ├── CacheStrategy.java           # 源文件身份：CONTENT / PATH / AUTO
│   ├── PdfMergeSupport.java         # PDFBox 合并封装（可选依赖隔离在这里）
│   ├── LibreOfficeClientExample.java # 可运行的用法示例（含全部调用方式）
│   ├── LibreOfficeFinder.java       # soffice 可执行文件查找
│   ├── LibreOfficeExportFormat.java # 内置导出格式枚举（docx / xlsx / pptx / pdf ...）
│   ├── LibreOfficeDocumentType.java # 文档模块识别（Writer / Calc / Impress / Draw）
│   ├── LibreOfficeProgressListener.java # 转换进度回调（阶段 + 每秒心跳）
│   ├── LibreOfficeProgressEvent.java # 进度事件（阶段、耗时、输入大小、错误）
│   ├── LibreOfficeInputFilter.java  # 内置导入过滤器枚举（CSV / TSV）
│   ├── LibreOfficeException.java    # 转换异常
│   └── spring/
│       ├── LibreOfficeAutoConfiguration.java  # Spring Boot 自动配置
│       └── LibreOfficeProperties.java         # 配置项
├── progress/
│   ├── ProgressBar.java       # 控制台文本进度条
│   ├── ProgressBarStyle.java  # 内置进度条样式
│   ├── ProgressEvent.java     # 进度快照
│   └── ProgressListener.java  # 进度变化钩子
├── reflect/ReflectUtils.java  # 反射工具：字段、方法、构造与 JDK 访问适配
├── string/StringFormat.java   # 字符串格式化
└── utils/
    ├── FormatUtils.java       # StringFormat 静态门面
    ├── MapUtils.java          # Map 构建与转换
    ├── ProgressBarUtils.java  # ProgressBar 静态门面
    └── Utils.java             # 通用工具：空判断、集合转 Map、日期转换、数据大小、安全取值、遍历
```

## 许可证

暂未指定，补充 `LICENSE` 文件后更新。
