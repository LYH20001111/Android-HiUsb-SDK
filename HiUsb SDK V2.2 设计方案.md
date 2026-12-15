# HiUsb SDK 技术设计文档

**版本：V2.2**  
**状态：架构方案确定版**  
**开发语言：Java**  
**通信方式：Android Open Accessory（AOA）+ USB**  
**序列化方式：JSON + Moshi**  
**协议版本：Protocol.VERSION = 2**

---

## 0. V2.2 变更摘要

V2.2 在 V2.1 的基础上调整了"契约归属"与"App 身份"两件事，目标是：

1. **Host 端零配置**：Host 只负责 `HiUsbClient` 初始化、连接、断开与业务接口调用，不写 `@HiUsbApp`、不配置注解处理器。
2. **Device 自定义 App 身份**：`id` 由 Device 自定义，同一台设备可以注册多个应用（如 `HiUsbDemo_01`、`HiUsbDemo_02`），Host 在运行期按 `appId` 选择目标应用。
3. **契约下沉到 API 库**：Proxy、Adapter、API Fingerprint 与契约索引在 `hiusb-api` 编译期生成并随 AAR 发布，两端天然共享同一契约。
4. **协议升级**：`Protocol.VERSION` 由 1 升到 2，API Fingerprint 不再包含 App ID，V2.1 与 V2.2 不互通。

主要结构调整：

| 项目 | V2.1 | V2.2 |
|---|---|---|
| Host 端声明 | 需要 `@HiUsbApp(role = HOST)` | 不需要任何注解 |
| Host 注解处理器 | 必须配置 | 不需要 |
| `@HiUsbApp` 位置 | 独立的空类 | 标在 Service 实现类上 |
| 一个 APK 的 App 数量 | 1 个 | 多个，相同 `id` 合并为一个 |
| App ID 归属 | 两端必须一致 | Device 自定义，Host 运行期选择 |
| Fingerprint 输入 | 含 App ID | 只含 Service 与方法/模型结构 |
| 契约生成位置 | 各业务模块 | `hiusb-api`（AAR）内 |
| Host 获取 Service | `getService(Class)` | `getService(Class, appId)` |
| 内部接口 | `HiUsbModule` | `HiUsbContract` + `HiUsbAppRegistry` |

生成物与索引：

| 生成物 | 生成位置 | 索引文件 |
|---|---|---|
| `HiUsbGeneratedContract`（Proxy/Adapter/指纹） | `hiusb-api` | `META-INF/hiusb/contract.idx` |
| `HiUsbGeneratedAppContract`（业务模块自定义接口） | 业务模块 | `META-INF/hiusb/app-contract.idx` |
| `HiUsbGeneratedApps`（多应用注册表与分发） | Device 业务模块 | `META-INF/hiusb/apps.idx` |

运行时由 `HiUsbModules.contract()` 合并 `contract.idx` 与 `app-contract.idx`，
由 `HiUsbModules.appRegistry()` 加载 `apps.idx`。

---

## 1. 项目概述

### 1.1 项目背景

HiUsb SDK 用于实现两台 Android 设备之间基于 USB AOA 协议的双向业务通信。

通信双方分别承担 Host 和 Device 角色：

- **Host：** 发起 USB 连接、调用 Device 暴露的业务接口、接收业务响应。
- **Device：** 作为 USB Accessory 被 Host 连接，向 Host 暴露业务服务，执行 Host 发起的业务请求并返回结果。

SDK 对业务开发者屏蔽 USB 底层通信、协议编解码、RPC 请求关联、线程调度、接口代理及服务分发等实现细节。

### 1.2 核心设计目标

1. Host 和 Device 使用同一个 SDK。
2. SDK 对外只发布一个 AAR。
3. 提供简单、统一的业务调用 API。
4. 使用 Request / Response 模型实现远程业务调用。
5. 通过编译期注解处理器生成代理和分发代码。
6. 核心调用链不依赖运行时反射。
7. USB 通信支持半包、粘包和大帧处理。
8. 统一错误处理、超时管理和连接生命周期。
9. 支持多业务 App 和多个 Service 的扩展。
10. 为未来 Event、文件传输及更多通信能力预留扩展空间。

### 1.3 V1 功能范围

V1 重点实现：

- Android AOA USB 通信。
- Host 与 Device Session 建立。
- 协议版本协商。
- App Registry 交换。
- API Fingerprint 校验。
- Request / Response RPC。
- Callback 结果通知。
- 请求超时处理。
- USB 断开和重连处理。
- 编译期 Proxy、Dispatcher 和 Registry 生成。

V1 暂不实现：

- Event 对外 API。
- RPC 取消。
- RPC 自动重试。
- 文件和大数据流式传输。
- Host 与 Device 多 Session 并发。
- 复杂服务发现机制。
- 运行时反射式 Service 扫描。

---

## 2. SDK 整体架构

### 2.1 对外发布方式

HiUsb SDK 最终只对外发布一个 SDK。

Host 和 Device 不需要分别依赖两个 SDK，也不需要分别维护两个 SDK 版本。

统一依赖示例：

```gradle
implementation "com.newlandnpt.sdk:hiusb:2.2.0"
```

Host 和 Device 根据自身角色调用不同 API。

例如：

Host：

```java
HiUsbClient client = HiUsbClient.create(context);
```

Device：

```java
HiUsbRuntime.initialize(context);
```

具体 API 名称和参数以最终 Java API 定义为准。

### 2.2 内部模块划分

虽然对外只有一个 SDK，但内部仍采用模块化设计，便于开发、测试和维护。

| 内部模块 | 职责 |
|---|---|
| hiusb-api | 公共 API、注解、Request / Response、Callback，以及编译期生成的契约（Proxy / Adapter / Fingerprint） |
| hiusb-processor | Java Annotation Processor、代码生成 |
| hiusb-host | Host 端连接管理、Proxy、请求管理 |
| hiusb-device | Device 端 Runtime、Service 管理、Dispatcher |
| hiusb-serialization | JSON 与 Moshi 序列化 |
| hiusb-transport | AOA、USB 数据收发、帧处理 |
| hiusb-rpc | RPC 协议、消息封装、Session、请求响应关联 |

以上是内部工程组织方式，不代表对外发布多个 SDK。

### 2.3 最终发布结构

对外只发布：

```text
hiusb.aar
```

该 AAR 集成运行时所需的公共 API、Host、Device、RPC、Transport 和 Serialization 实现。

Processor 作为编译期工具参与业务项目构建，不需要作为运行时组件被加载。

最终发布时应确保：

- Host 和 Device 均可以依赖同一个 SDK。
- 不需要业务开发者手动组合多个运行时 AAR。
- 公共 API 和运行时依赖关系统一。
- SDK 内部模块统一版本管理。

### 2.4 整体架构图

```text
                    HiUsb SDK
                        |
          +-------------+-------------+
          |                           |
       Host API                    Device API
          |                           |
      Host Runtime                Device Runtime
          |                           |
        RPC Proxy                 RPC Dispatcher
          |                           |
          +------------+--------------+
                       |
                    RPC Layer
                       |
                Serialization Layer
                       |
                 Transport Layer
                       |
                 AOA / USB Layer
                       |
                  USB Physical
                       |
                Android USB AOA
```

---

## 3. 技术选型

| 项目 | 技术方案 |
|---|---|
| 开发语言 | Java |
| 最低 Android API | 暂定 API 23 |
| 通信协议 | Android AOA |
| 物理传输 | USB |
| RPC 模型 | Request / Response |
| 数据格式 | JSON |
| 字符编码 | UTF-8 |
| JSON 库 | Moshi |
| 编译期处理 | Java Annotation Processing |
| 代码生成 | JavaPoet |
| 运行时反射 | 核心路由不依赖运行时反射 |
| 回调线程 | Host Callback 统一主线程 |
| 对外 SDK | 单一 AAR |
| 版本管理 | 统一 SDK 版本 |

V1 仅支持 Java，不支持 Kotlin/KSP 代码生成。

---

## 4. 核心通信模型

### 4.1 通信模型

HiUsb 使用 RPC 模型实现业务通信。

基本流程：

1. Host 获取 Device 提供的业务 Service。
2. Host 调用 Service 的业务方法。
3. Host SDK 将调用转换为 RPC Request。
4. Request 经过序列化后通过 USB 发送。
5. Device SDK 接收并解析 Request。
6. Dispatcher 根据 App、Service 和 Method 信息找到目标实现。
7. Device 执行业务方法。
8. 业务方法通过 Callback 返回结果。
9. Device SDK 将结果封装成 Response。
10. Host SDK 接收 Response 并匹配原始 Request。
11. Host Callback 收到成功或失败结果。

### 4.2 消息类型

V1 定义以下主要消息类型：

| 消息类型 | 作用 |
|---|---|
| HANDSHAKE | 协议握手和版本协商 |
| APP_REGISTRY | App 和业务 API 信息交换 |
| REQUEST | RPC 请求 |
| RESPONSE | RPC 响应 |
| EVENT | 为未来事件通信预留，V1 不开放 API |

### 4.3 Request / Response / Event 基类

三种消息类型拥有独立的父类。

```java
public abstract class HiUsbRequest {
}
```

```java
public abstract class HiUsbResponse {
}
```

```java
public abstract class HiUsbEvent {
}
```

业务 Request、Response 和未来 Event 分别继承对应父类。

### 4.4 业务数据模型与 RPC 元数据分离

业务数据模型不能混入 RPC 内部元数据。

以下字段属于通信协议层，不允许放入业务 Request / Response：

- requestId
- sessionId
- appId
- serviceId
- methodId
- protocolVersion
- apiFingerprint

这些字段由 SDK 内部维护。

---

## 5. App 与 Service 设计

### 5.1 App 定义

Device 业务 APK 通过 `@HiUsbApp` 声明自己提供的业务 App，注解标注在 Service 实现类上。

```java
@HiUsbApp(
    id = "HiUsbDemo_01",
    name = "支付应用 01",
    services = {HiUsbPaymentService.class, HiUsbQueryService.class}
)
public class HiUsbPaymentServiceImpl extends HiUsbPaymentService {
}
```

说明：

- `id` 是逻辑 App 唯一标识，由 Device 侧自定义，不依赖 Host 端任何配置。
- `name` 是用于展示和诊断的名称。
- `services` 可省略：省略时从实现类的父类链自动推导。
- `@HiUsbApp` 使用 SOURCE Retention。
- 一个 APK 允许声明多个 App，`id` 必须唯一。
- 相同 `id` 标注在多个实现类上时，会合并为同一个 App（用于一个 App 拥有多个 Service）。
- 一个 App 可以拥有多个 Service。

一个 APK 注册多个 App 的示例：

```java
@HiUsbApp(id = "HiUsbDemo_01", name = "支付应用 01", services = HiUsbPaymentService.class)
public class HiUsbPaymentServiceImpl extends HiUsbPaymentService { }

@HiUsbApp(id = "HiUsbDemo_01", name = "支付应用 01", services = HiUsbQueryService.class)
public class HiUsbQueryServiceImpl extends HiUsbQueryService { }

@HiUsbApp(id = "HiUsbDemo_02", name = "查询应用 02", services = HiUsbQueryService.class)
public class HiUsbQueryServiceImpl02 extends HiUsbQueryService { }
```

上例中 `HiUsbDemo_01` 提供两个 Service，`HiUsbDemo_02` 提供同一个 `HiUsbQueryService`，
Host 通过 `getService(HiUsbQueryService.class, appId)` 明确指定目标应用。

> 注意：注解处理器无法读取已编译 AAR 中的 `@HiUsbMethod`，因此 Device 端的 Service
> 发现完全依赖 `@HiUsbApp` 的 `services` 声明或实现类父类推导，不做全局扫描。

### 5.2 Service 定义

Service 使用抽象类定义。

```java
public abstract class HiUsbPaymentService extends HiUsbServices {

    @HiUsbMethod(id = "cardPayment")
    public abstract void cardPayment(
        CardPaymentRequest request,
        HiUsbCallback<CardPaymentResponse> callback
    );

}
```

约束：

- Service 必须继承 `HiUsbServices`。
- 远程方法必须是 public abstract。
- 一个业务方法接收一个 Request 和一个 Callback。
- 不支持方法重载。
- V1 不支持泛型 Service。
- `@HiUsbMethod` 使用 CLASS Retention。
- MethodId 由注解明确指定。
- MethodId 是唯一来源，不允许两端自行推导。

### 5.3 Service 实现

Device 业务开发者只需要实现业务方法，并在实现类上标注 `@HiUsbApp`。

```java
@HiUsbApp(
    id = "HiUsbDemo_01",
    name = "支付应用 01",
    services = HiUsbPaymentService.class
)
public class HiUsbPaymentServiceImpl extends HiUsbPaymentService {

    @Override
    public void cardPayment(
        CardPaymentRequest request,
        HiUsbCallback<CardPaymentResponse> callback
    ) {
        try {
            CardPaymentResponse response = doPayment(request);
            callback.onSuccess(response);
        } catch (Exception e) {
            callback.onError(
                ERROR_PAYMENT_FAILED,
                e.getMessage()
            );
        }
    }

}
```

实现类 Override 方法时不需要重复添加 `@HiUsbMethod`。

Host 端与 Device 端完全对称：Host 只依赖 `hiusb-api` 中定义好的 Service 类型，不写任何注解：

```java
HiUsbClient client = HiUsbClient.create(context);
client.connect(device);

// appId 由业务层显式指定，可来自 deviceApps() 或用户选择
HiUsbPaymentService service = client.getService(HiUsbPaymentService.class, "HiUsbDemo_01");
service.cardPayment(request, callback);
```

### 5.4 Service 实例管理

Service 实例由 Device Runtime 管理。

V1 规则：

- 一个 Device 业务 App 同一时刻只允许一个活动 Host Session。
- 每个 Session 创建对应的 Service 实例。
- Service 实例生命周期与 Session 绑定。
- Session 断开后 Runtime 释放对应 Service 实例。
- 业务开发者不需要实现 `onCreate()` 或 `onDestroy()`。
- 不要求业务开发者实现额外生命周期接口。

可选扩展：

Service 实现类可以选择实现 Java `AutoCloseable`。

如果实现了，Runtime 在 Session 结束、释放实例时调用 `close()`。

不实现 `AutoCloseable` 不影响 Service 正常使用。

### 5.5 Service 并发规则

同一个 Session 内：

- 允许多个 RPC 并发执行。
- 同一个 Service 的不同方法也允许并发。
- SDK 不自动对业务 Service 加锁。
- 业务开发者负责保护共享状态和线程安全。

### 5.6 硬件资源管理

底层硬件资源属于 Device Runtime 级别统一管理。

Service 实例不应重复创建底层硬件资源。

硬件资源生命周期由 Runtime 负责。

---

## 6. Request / Response 数据模型

### 6.1 Request 示例

```java
public class CardPaymentRequest extends HiUsbRequest {

    public String orderId;

    public long amount;

    public String currency;

}
```

### 6.2 Response 示例

```java
public class CardPaymentResponse extends HiUsbResponse {

    public String transactionId;

    public boolean success;

    public String message;

}
```

### 6.3 Callback 定义

```java
public interface HiUsbCallback<T> {

    void onSuccess(T response);

    void onError(int code, String message);

}
```

Callback 统一使用：

```java
onError(int code, String message)
```

Host 侧所有 Callback 统一在主线程执行。

Device 侧业务方法由 SDK 的工作线程执行，业务 Callback 由 SDK 负责转换为 RPC Response。

### 6.4 参数约束

V1 业务方法只允许：

```java
public abstract void method(
    ConcreteRequest request,
    HiUsbCallback<ConcreteResponse> callback
);
```

不支持：

- 多个 Request 参数。
- 多个 Callback。
- 泛型 Request。
- 泛型 Response。
- 方法重载。
- 直接返回业务对象。
- 直接通过 Future 或 Promise 返回结果。

---

## 7. 注解与编译期代码生成

### 7.1 注解定义

V2.2 使用两个核心注解：

```java
// 只用于 Device 侧，标注在 Service 实现类上
@HiUsbApp(id = "HiUsbDemo_01", name = "支付应用 01")
```

```java
// 标注在 Service 的远程方法上
@HiUsbMethod(id = "cardPayment")
```

不使用 `@HiUsbService`。

Service 类型本身就是业务接口定义，不需要额外注解。

Host 侧不使用 `@HiUsbApp`：Host 只依赖 `hiusb-api` 中已编译的 Service 类型。

### 7.2 Annotation Processor

使用 Java Annotation Processing 和 JavaPoet 实现代码生成。

代码在编译期生成，不依赖运行时反射扫描。

V2.2 中处理器有两种工作模式：

| 模式 | 触发条件 | 生成物 |
|---|---|---|
| 契约模式 | 编译单元内有 `@HiUsbMethod` 且没有已编译契约 | `HiUsbGeneratedContract`、Proxy、Adapter、`contract.idx` |
| 业务模块模式 | 依赖中已存在 `HiUsbGeneratedContract` | 自定义接口对应的 `HiUsbGeneratedAppContract` / `app-contract.idx`，以及 `HiUsbGeneratedApps` / `apps.idx` |

`hiusb-api` 自身以契约模式运行，因此 Host 业务工程无需配置处理器。

### 7.3 Host 端生成代码

V2.2 起，Host 端不再生成任何代码。

Service Proxy、Proxy Factory、API Metadata、Method Metadata 与 API Fingerprint 统一在 `hiusb-api`
模块编译期生成，随 AAR 一起发布：

- `HiUsbGeneratedContract`：实现 `HiUsbContract`，提供 Service 元数据、Proxy 工厂与 Adapter 注册。
- `HiUsbXxxService_HiUsbProxy`：把 Java 方法调用转换为 RPC Request。
- `HiUsbXxxJsonAdapter`：Request / Response 的 Moshi Adapter。
- `META-INF/hiusb/contract.idx`：契约实现类的索引。

Host 业务 APK 因此不需要 `annotationProcessor`，只需依赖 AAR 即可调用接口。

### 7.4 Device 端生成代码

Device Processor 生成：

- `HiUsbGeneratedApps`：实现 `HiUsbAppRegistry`，包含多个 App 的元数据。
- Service Factory：按 `(appId, serviceId)` 创建 Service 实例。
- Dispatcher：按 `(appId, serviceId, methodId)` 定位业务方法并执行。
- App Registry 与 App Metadata。
- `META-INF/hiusb/apps.idx`：注册表实现类的索引。

API Metadata、Proxy、Adapter 与 Fingerprint 不在业务模块重复生成，直接复用 AAR 中的契约。
若业务模块自定义了 Service 接口（接口源码在业务模块内），则额外生成
`HiUsbGeneratedAppContract` 与 `META-INF/hiusb/app-contract.idx`，运行时与 AAR 契约合并。

### 7.5 生成包名

统一生成包名：

```text
com.newlandnpt.sdk.hiusb.generated
```

### 7.6 编译期错误检查

以下情况必须在编译期尽可能报错：

- `@HiUsbApp` 缺少必要字段（`id`、`name`）。
- `@HiUsbApp` 标注在抽象类、泛型类或没有 public 无参构造器的类上。
- `@HiUsbApp` 所在类既未实现 `HiUsbServices` 子类，也未声明 `services`。
- 同一 APK 内出现重复的 `appId` 时按合并处理，但若多个实现类声明了同一个 Service 则报错。
- Service 未继承 `HiUsbServices`。
- 远程方法不是 public abstract。
- 远程方法参数不符合规定。
- Request 未继承 `HiUsbRequest`。
- Response 未继承 `HiUsbResponse`。
- MethodId 重复。
- Service 不符合 V2.2 约束。
- 不支持的泛型或重载方法。
- 无法生成对应 Proxy 或 Dispatcher。

### 7.7 增量编译与 Variant

Processor 应支持增量编译。

Debug 和 Release Variant 独立生成对应 Registry 和 Fingerprint。

V2.2 的 Registry 与契约索引由各模块的注解处理器独立生成，不跨模块聚合：

- `hiusb-api` 产出 `contract.idx`；
- 业务模块产出 `app-contract.idx` 与 `apps.idx`；
- 运行时由 `HiUsbModules` 通过 ClassLoader 资源查询完成合并。

因此不需要独立的 Gradle Plugin。

---

## 8. App Registry

### 8.1 Registry 作用

Device 在 Session 建立后向 Host 提供 App Registry。

Registry 用于告诉 Host：

- Device 提供了哪些 App（可以多个）。
- 每个 App 包含哪些 Service。
- 每个 Service 包含哪些远程方法。
- 每个 App 和 Service 对应的 API Fingerprint。
- App 的版本信息。

Host 通过 `HiUsbClient.deviceApps()` 读取该列表，并在调用时显式传入目标 `appId`：

```java
for (HiUsbAppInfo app : client.deviceApps()) {
    Log.i(TAG, app.appId() + " / " + app.appName() + " / " + app.services().size());
}
HiUsbQueryService service = client.getService(HiUsbQueryService.class, "HiUsbDemo_02");
```

### 8.2 Registry 内容

建议包含：

```json
{
  "apps": [
    {
      "appId": "HiUsbDemo_01",
      "appName": "支付应用 01",
      "appVersion": "1.0.0",
      "apiFingerprint": "xxxxxxxx",
      "services": []
    },
    {
      "appId": "HiUsbDemo_02",
      "appName": "查询应用 02",
      "appVersion": "1.0.0",
      "apiFingerprint": "xxxxxxxx",
      "services": []
    }
  ]
}
```

以上为结构示意，最终字段定义由协议规范统一确定。

### 8.3 Registry 规则

- 一个 APK 可以声明多个 `@HiUsbApp`，`appId` 必须唯一。
- 相同 `appId` 的多个实现类合并为同一个 App。
- 一个 App 可以包含多个 Service。
- 一个 Service 可以被多个 App 同时提供，由 Host 通过 `appId` 选择。
- App 可以配置启用或禁用。
- 禁用的 App 不出现在 Registry。
- V2.2 不需要 App 图标。
- App 版本用于展示、日志和诊断。
- App 版本不替代 API Fingerprint。

### 8.4 Registry 生成

Registry 由 Device 业务模块的注解处理器生成，实现类为 `HiUsbGeneratedApps`，
索引文件为：

```text
META-INF/hiusb/apps.idx
```

运行时由 `HiUsbModules.appRegistry()` 通过资源索引加载，不在运行时扫描 JAR 或 AAR，
也不依赖跨 Gradle 模块的 Registry 聚合。

---

## 9. API Fingerprint

### 9.1 设计目的

API Fingerprint 用于判断 Host 和 Device 对业务接口定义是否一致。

Protocol Version 用于检查通信协议兼容性。

API Fingerprint 用于检查业务 API 兼容性。

两者不能互相替代。

### 9.2 Fingerprint 组成

Fingerprint 根据稳定、规范化的 API 描述计算。

Service 级 Fingerprint 纳入：

- Service 标识（Service 类型全名）。
- MethodId。
- Request 类型。
- Response 类型。
- Request 字段结构。
- Response 字段结构。
- 字段类型。
- 字段必填/可空属性。
- Moshi JSON 字段名。
- 枚举类型和枚举值。

App 级 Fingerprint 由该 App 声明的 `(serviceId → serviceFingerprint)` 集合计算。

**App ID 不参与任何一级 Fingerprint。** 原因是 App ID 由 Device 自定义、Host 在编译期未知；
把它排除后，同一接口在不同 App 下的契约指纹完全相同，Host 侧生成的 Proxy 可以被任意 App 复用，
同时"两端契约一致"依然可以通过对比同一 `serviceId` 的指纹严格校验。

### 9.3 不纳入内容

以下内容不能参与 Fingerprint：

- 编译时间。
- 本地文件路径。
- 代码生成顺序。
- 临时文件名。
- 构建机器信息。
- 不稳定的类扫描顺序。

### 9.4 计算方式

建议使用规范化 JSON 描述作为 Fingerprint 输入，再使用 SHA-256 计算摘要。

### 9.5 校验规则

V1 使用严格匹配策略：

- Fingerprint 相同：允许调用。
- Fingerprint 不同：拒绝对应 Service 调用。
- 不自动推断字段兼容性。
- 不自动忽略 API 变化。
- 不自动降级或转换业务数据。

建议支持 App 和 Service 两级 Fingerprint，便于定位不兼容范围。

---

## 10. RPC 协议设计

### 10.1 统一 Envelope

所有 RPC 消息统一使用 Envelope 封装。

包括：

- HANDSHAKE。
- APP_REGISTRY。
- REQUEST。
- RESPONSE。
- 未来 EVENT。

握手之前 SessionId 可以为空或使用协议定义的特殊值。

### 10.2 消息结构

建议统一结构：

```json
{
  "type": "REQUEST",
  "protocolVersion": 2,
  "sessionId": "session-xxxx",
  "requestId": "request-xxxx",
  "appId": "HiUsbDemo_01",
  "serviceId": "com.newlandnpt.sdk.hiusb.api.service.HiUsbPaymentService",
  "methodId": "cardPayment",
  "payload": {}
}
```

不同消息类型根据需要使用对应字段。

未使用的字段不需要强制填充。

### 10.3 RequestId

每次 RPC 请求都必须生成唯一 RequestId。

V1 使用 UUID v4。

RequestId 用于：

- 请求与响应匹配。
- PendingRequest 管理。
- 超时处理。
- 日志追踪。

RequestId 不等于业务幂等键。

### 10.4 Response

Response 使用统一状态字段。

V1 定义：

| 状态 | 含义 |
|---|---|
| SUCCESS | 请求成功 |
| BUSINESS_ERROR | 业务执行失败 |
| INVALID_REQUEST | 请求格式或参数不合法 |
| APP_NOT_FOUND | App 不存在 |
| METHOD_NOT_FOUND | Method 不存在 |
| INTERNAL_ERROR | SDK 内部错误 |

建议字段：

```json
{
  "type": "RESPONSE",
  "requestId": "request-xxxx",
  "status": "SUCCESS",
  "payload": {},
  "errorCode": 0,
  "errorMessage": ""
}
```

具体状态与错误码的映射应由协议统一规定。

### 10.5 错误消息

V1 不单独定义 ERROR 消息类型。

能够关联 Request 的错误统一通过 RESPONSE 返回。

无法关联 Request 的严重协议错误可以直接终止 Session。

### 10.6 心跳

V1 不实现 HEARTBEAT。

优先依赖 USB I/O 错误判断连接状态。

如果后续实际设备测试发现 USB 连接存在无法及时发现的假连接问题，再增加心跳机制。

---

## 11. RPC 超时与并发

### 11.1 默认超时

每个 RPC 默认超时时间：

```text
30 秒
```

V1 支持全局配置超时时间。

不支持单独配置每个业务方法的超时时间。

### 11.2 超时起点

从 Host 提交业务调用时开始计时。

发送排队时间也计入超时时间。

### 11.3 超时行为

Host 超时后：

- PendingRequest 被清理。
- 对应 Callback 收到 `onError()`。
- 超时错误码为 SDK 定义的超时错误码。
- 不再等待该请求的 Response。

Host 超时不代表 Device 业务自动终止。

Device 业务允许继续执行。

### 11.4 RPC 取消

V1 不支持 RPC Cancel。

### 11.5 自动重试

V1 不支持 RPC 自动重发。

不保证 Exactly-once。

### 11.6 业务幂等性

对于支付、交易等重要业务：

如果 Host 发出请求后发生断线，可能无法确定 Device 是否已经完成业务。

因此业务层应自行设计：

- 业务订单号。
- 业务幂等键。
- 交易状态查询。
- 重复请求识别。

SDK 不自动重试业务请求。

### 11.7 并发策略

Device 允许多个 RPC 并发执行。

默认最大并发数：

```text
4
```

支持全局配置。

超过最大并发数时：

- 不进行无限排队。
- 立即返回 BUSY 错误。
- 不影响已经执行的 RPC。

### 11.8 线程池

建议使用固定 4 线程的业务执行线程池。

线程池拒绝策略为返回 BUSY。

SDK 不自动对同一 Service 的业务方法加锁。

业务开发者需要自行保证共享状态线程安全。

---

## 12. Session 管理

### 12.1 Session 建立

Session 建立流程：

1. USB 连接建立。
2. Host 和 Device 完成 HANDSHAKE。
3. 双方交换 Protocol Version（V2.2 为 2）。
4. Protocol Version 严格匹配。
5. Device 发送 App Registry（可包含多个 App）。
6. Host 记录对端 App 列表，业务层可通过 `deviceApps()` 读取。
7. 业务层显式指定 `appId` 调用 `getService(Class, appId)`。
8. Host 在获取 Service 时对目标 App 与 Service 进行 API Fingerprint 校验。
9. 校验通过后允许业务调用。

### 12.2 Protocol Version

Protocol Version 用于检查 SDK 通信协议兼容性。

V2.2 当前取值为 2，采用严格匹配：

```text
Host Protocol Version == Device Protocol Version
```

不一致时拒绝建立业务 Session，返回 `PROTOCOL_VERSION_MISMATCH`。

### 12.3 API Fingerprint

API Fingerprint 在 Registry 交换后校验。

不一致时拒绝对应 Service 调用。

### 12.4 Session 并发限制

V1：

- 一个 Device 业务 App 同时只允许一个活动 Host Session。
- Host 同时只允许一个 USB Session。
- 多设备场景需要用户或业务层明确选择目标设备。
- 不自动连接第一个发现的 USB 设备。

### 12.5 Session 断开

USB 断开后：

- Session 结束。
- 清理 PendingRequest。
- 未完成请求 Callback 返回连接断开错误。
- 迟到 Response 丢弃。
- 释放当前 Session 对应 Service 实例。
- 不自动恢复断开前 RPC。

### 12.6 旧 Session 结果处理

Session 断开时不强制中止业务任务。

旧 Session 对应的业务任务可以自行结束。

但是：

- 旧 Session 的 Callback 不再产生有效 Response。
- 旧 Session 的迟到结果必须丢弃。
- 新 Session 不得接收旧 Session 的结果。

---

## 13. USB Transport

### 13.1 传输方式

使用 Android AOA 进行 Host 和 Device 之间的 USB 数据传输。

Transport 层负责：

- USB 设备发现。
- USB 权限。
- AOA 模式切换。
- USB 连接建立。
- 输入输出流管理。
- 数据收发。
- 连接异常检测。
- 资源释放。

### 13.2 数据帧格式

采用固定 4 字节长度头。

格式：

```text
+----------------------+----------------------+
| Length (4 Bytes)     | Payload              |
+----------------------+----------------------+
```

Length 使用 Big Endian。

Length 表示 Payload 的字节数，不包含长度头自身。

### 13.3 Payload

Payload 使用：

```text
UTF-8 JSON
```

每个逻辑帧只承载一条 RPC 消息。

### 13.4 半包处理

接收端必须支持半包。

不能假设一次 USB Read 就能获得完整消息。

必须持续读取，直到获得完整长度头和完整 Payload。

### 13.5 粘包处理

接收端必须支持粘包。

一次读取可能获得多条完整消息。

接收端应根据长度头连续解析所有完整帧。

### 13.6 多次读取

接收端必须支持：

- 长度头分多次读取。
- Payload 分多次读取。
- 一次读取多条消息。
- 一次读取包含上一条消息尾部和下一条消息头部。

### 13.7 最大帧长度

V1 最大帧长度：

```text
1 MiB
1,048,576 Bytes
```

接收端必须在分配大块内存前检查 Length。

非法长度或超限长度应触发协议错误处理。

### 13.8 大数据传输

V1 不通过提高 RPC 最大帧长度支持大图片或文件。

未来如需支持大数据，应单独设计流式传输协议。

### 13.9 USB 断开处理

USB I/O 发生不可恢复错误时：

- 标记连接断开。
- 结束 Session。
- 清理 PendingRequest。
- 释放 USB 资源。
- 通知 Host Callback。
- 丢弃旧 Session 消息。

---

## 14. Moshi 序列化

### 14.1 序列化方式

使用 Moshi 处理 JSON 序列化和反序列化。

统一使用 UTF-8。

序列化 API 不对业务开发者开放。

业务开发者只操作 Java Request / Response 对象。

### 14.2 Adapter 生成

HiUsb Processor 负责检查业务模型定义。

Moshi Codegen 负责生成对应 JsonAdapter。

避免运行时反射式模型扫描。

### 14.3 自定义 Adapter

允许受控的自定义 Moshi Adapter。

自定义 Adapter 的行为必须纳入 API 兼容性管理，或受到明确的版本约束。

不能因为自定义 Adapter 导致两端 JSON 语义不一致。

### 14.4 Null 处理

V1：

- Null 字段允许输出为 JSON null。
- 接收端需要区分字段缺失和字段值为 null。
- 字段必填/可空属性纳入 API Fingerprint。

### 14.5 未知字段

接收端忽略未知字段。

但 V1 API Fingerprint 仍严格匹配。

忽略未知字段主要用于解析健壮性，不代表自动支持 API 兼容。

---

## 15. Host API 设计

### 15.1 创建 Client

建议使用简单创建方式：

```java
HiUsbClient client = HiUsbClient.create(context);
```

V1 暂不引入复杂 Builder。

### 15.2 连接管理

Host API 至少提供：

```java
connect()
disconnect()
isConnected()
getConnectionState()
release()
```

具体连接参数及 Callback 签名由 API 设计阶段统一定义。

### 15.3 连接状态

建议状态：

| 状态 | 含义 |
|---|---|
| DISCONNECTED | 未连接 |
| CONNECTING | 正在连接 |
| CONNECTED | 已连接 |
| DISCONNECTING | 正在断开 |
| ERROR | 连接错误 |

### 15.4 USB 设备监听

提供 USB 插入和拔出监听。

需要明确：

USB 插入不等于 RPC Session 已经建立。

只有握手和 Registry 校验完成后，才视为业务连接成功。

### 15.5 获取 Service Proxy

Host 通过 Service 抽象类型 + 目标 `appId` 获取自动生成 Proxy。

示意：

```java
// 连接后先看对端有哪些应用
List<HiUsbAppInfo> apps = client.deviceApps();

// 显式指定 appId
HiUsbPaymentService service =
    client.getService(HiUsbPaymentService.class, "HiUsbDemo_01");
```

说明：

- `getService` 必须显式传入 `appId`，不存在"默认应用"的隐式行为。
- `appId` 为空时返回 `APP_NOT_FOUND`。
- 目标 App 未提供该 Service 时返回 `SERVICE_NOT_FOUND`。
- 本地契约与对端上报的 Service 指纹不一致时返回 `API_FINGERPRINT_MISMATCH`。

### 15.6 Proxy 生命周期

Proxy 与当前 Session 绑定。

断线后旧 Proxy 失效。

重新连接后需要重新获取 Proxy。

### 15.7 disconnect 与 release

两者职责不同。

`disconnect()`：

- 断开当前 USB Session。
- 清理当前连接相关资源。
- Client 本身可以继续使用。
- 后续可以重新连接。

`release()`：

- 释放 Client 所有资源。
- 停止内部线程和监听。
- 释放相关对象。
- Client 不允许继续使用。

---

## 16. Device API 设计

### 16.1 Runtime 初始化

建议通过 ContentProvider 自动初始化 Device Runtime。

目标是尽量减少业务开发者的接入工作。

业务开发者不需要额外实现复杂初始化流程。

该方案需要重点验证：

- Android 不同版本的启动顺序。
- ContentProvider 初始化时机。
- 进程启动行为。
- 后台启动限制。
- 多进程环境。
- SDK 初始化失败处理。

### 16.2 Manifest

SDK AAR 自动提供必要的 Manifest 配置。

业务 APK 通过 Android Manifest 合并获得 SDK 所需组件配置。

### 16.3 Service 实现

业务开发者只需要实现 Service 业务方法，并在实现类上标注 `@HiUsbApp`。

同一个 `appId` 可以标注多个实现类，从而让一个应用包含多个 Service。

不需要自行创建 USB 线程、RPC Dispatcher 或 Session 管理对象。

### 16.4 后台运行策略

V1 默认不启动常驻 Service。

普通模式以前台运行场景为主。

不承诺在所有设备、所有锁屏和后台环境下始终保持 USB 通信。

如果未来需要更强的后台连接能力，再单独设计前台服务模式。

### 16.5 Runtime 生命周期

Runtime 负责：

- USB Accessory 管理。
- Session 管理。
- App Registry 管理。
- Service Factory。
- Service 实例创建和释放。
- RPC Dispatcher。
- 业务执行线程池。
- 底层硬件资源管理。

---

## 17. 安全设计

### 17.1 安全目标

USB 物理连接不等于可信通信。

V1 需要考虑：

- 连接身份认证。
- 消息完整性。
- 防重放。
- Session 隔离。
- 业务授权。

### 17.2 身份认证

建议采用 Challenge-Response + HMAC 机制。

但必须先明确双方信任关系。

Challenge-Response 本身不能在完全没有预置信任的情况下凭空建立身份可信性。

因此需要设计：

- 密钥生成。
- 密钥存储。
- 密钥分发。
- 设备绑定。
- 密钥轮换。
- 密钥失效处理。

具体密钥管理方案应与产品部署环境匹配。

### 17.3 消息完整性

建议对关键消息增加完整性保护。

敏感业务数据需要根据部署安全要求决定是否加密。

### 17.4 防重放

建议：

- 每次 Session 使用新的随机标识。
- 认证过程引入 Challenge。
- 消息与当前 Session 绑定。
- 拒绝旧 Session 消息。
- 验证消息完整性。

### 17.5 设备白名单

预留设备白名单能力。

是否强制启用取决于实际业务部署场景。

### 17.6 App 和 Method 授权

Registry 只表示 Device 声明了哪些业务接口，不等于所有接口都允许任意 Host 调用。

未来可增加：

- App 级授权。
- Service 级授权。
- Method 级授权。

---

## 18. 错误码体系

### 18.1 统一 Callback 错误

统一：

```java
onError(int code, String message)
```

程序应依赖错误码判断，不应依赖 message 文本判断。

### 18.2 错误码范围

建议划分：

| 范围 | 类型 |
|---|---|
| 1000–1999 | USB |
| 2000–2999 | Session |
| 3000–3999 | RPC |
| 4000–4999 | App / Service |
| 5000–5999 | Serialization |
| 6000–6999 | Security |
| 7000–7999 | Runtime |
| 8000–8999 | Business |

### 18.3 业务错误码

允许业务开发者自定义错误码。

SDK 系统错误码与业务错误码应明确区分。

SDK 负责透传业务错误码，不负责解释业务错误码含义。

### 18.4 错误消息

SDK 系统错误消息使用稳定的英文标识。

业务错误消息由业务开发者决定。

错误码才是程序逻辑判断依据。

---

## 19. Android 平台适配

### 19.1 最低版本

暂定最低 Android API Level：

```text
23（Android 6.0）
```

最终需要结合目标设备覆盖情况、AOA 支持情况和 USB 权限行为进行验证。

### 19.2 USB 设备选择

Host 同时只允许一个活动 USB Session。

如果发现多个 USB 设备：

- 需要明确选择目标设备。
- 不自动连接第一个发现的设备。

### 19.3 前后台行为

V1 主要支持普通前台运行场景。

不保证任意 Android 设备在锁屏、后台、进程被回收等情况下始终维持连接。

未来可根据实际需求增加前台服务增强模式。

---

## 20. SDK 发布与版本管理

### 20.1 发布方式

HiUsb SDK 对外只发布一个 AAR。

Host 和 Device 共用同一版本。

### 20.2 统一版本号

所有内部模块跟随统一 SDK 版本号。

例如：

```text
HiUsb SDK 2.2.0
```

不分别维护：

- Host SDK 版本。
- Device SDK 版本。
- RPC SDK 版本。
- Transport SDK 版本。

### 20.3 BOM

V1 不需要单独提供 BOM。

因为对外只有一个 SDK 依赖，不存在多个独立 HiUsb 组件版本需要统一管理的问题。

### 20.4 Gradle Plugin

V1 暂不单独发布 HiUsb Gradle Plugin。

如果 Registry 聚合和 Variant 处理无法通过现有构建方式可靠实现，再考虑引入。

### 20.5 Maven 仓库

优先使用私有 Maven 仓库。

未来根据 SDK 的开放和分发策略，再考虑发布到 Maven Central。

---

## 21. Event 扩展设计

### 21.1 V1 范围

V1 不开放 Event API。

普通业务方法统一通过：

```java
callback.onSuccess(response);
callback.onError(code, message);
```

返回结果。

### 21.2 协议预留

底层消息类型保留 EVENT。

但不提供业务开发者可调用的 Event 发布和订阅接口。

### 21.3 未来扩展方向

未来可以考虑：

- Device → Host Event。
- Host 订阅 Event。
- 多 Listener。
- Event 顺序。
- 离线缓存。
- Host → Device Event。

这些能力不属于 V1 已实现范围。

---

## 22. 关键运行流程

### 22.1 Host 连接流程

```text
Host Application
       |
HiUsbClient.create()
       |
发现 USB 设备
       |
申请 USB 权限
       |
建立 AOA 连接
       |
创建 USB Transport
       |
发送 HANDSHAKE
       |
Protocol Version 校验
       |
接收 APP_REGISTRY
       |
记录 deviceApps()（可含多个 App）
       |
Session 建立成功
       |
业务层选择 appId
       |
getService(Type, appId) + API Fingerprint 校验
```

### 22.2 Device 启动流程

```text
Android Application
       |
SDK 自动初始化
       |
Device Runtime
       |
加载编译期生成的 Registry
       |
初始化 USB Accessory 管理
       |
等待 Host 连接
       |
建立 Session
       |
按 (appId, serviceId) 创建 Service 实例
       |
接收 RPC Request
       |
Dispatcher 分发
       |
执行业务方法
       |
Callback 返回结果
       |
发送 RPC Response
```

### 22.3 RPC 调用流程

```text
Host Business
      |
Service Proxy
      |
生成 RequestId
      |
创建 PendingRequest
      |
启动超时计时
      |
Request 序列化
      |
USB Transport
      |
Device Dispatcher
      |
Service Business Method
      |
Callback.onSuccess / onError
      |
Response 序列化
      |
USB Transport
      |
Host Response Decoder
      |
根据 RequestId 匹配
      |
移除 PendingRequest
      |
主线程 Callback
```

---

## 23. 稳定性与异常处理

### 23.1 USB 断开

断开时清理 Session、PendingRequest 和 USB 资源。

所有未完成请求通过统一错误 Callback 返回连接断开错误。

### 23.2 非法消息

遇到非法长度、无法解析的协议结构或严重协议错误时，根据错误级别拒绝消息或结束 Session。

### 23.3 超时

单个请求超时不能影响其他请求。

超时请求从 PendingRequest 中移除。

### 23.4 迟到响应

超时或 Session 结束后的迟到 Response 必须丢弃。

### 23.5 业务异常

单个业务方法抛出的异常不能导致整个 Device Runtime 崩溃。

SDK 应捕获业务执行异常并转换为统一错误 Response。

### 23.6 线程安全

需要重点保证：

- PendingRequest 线程安全。
- Session 状态线程安全。
- USB 输入输出资源安全。
- Service 实例管理安全。
- Callback 只回调一次。
- 超时和 Response 竞争时只允许一个结果生效。

---

## 24. 测试与验收

### 24.1 设备测试环境

至少准备：

- 一台 Host Android 设备。
- 一台 Device Android 设备。

最好覆盖不同 Android 版本和不同设备厂商。

### 24.2 RPC 测试

验证：

- 正常 Request / Response。
- 业务异常。
- 非法 Request。
- 超时。
- 断线。
- 迟到 Response。
- 多个请求并发。
- BUSY 拒绝。
- 一个请求超时不影响其他请求。

### 24.3 并发测试

默认并发数为 4。

验证：

- 4 个请求可以并发执行。
- 超过限制时返回 BUSY。
- 一个请求异常不影响其他请求。
- 一个请求超时不影响其他请求。
- 多线程下 PendingRequest 不发生错误匹配。

### 24.4 USB 测试

验证：

- 连续 10,000 条消息。
- 半包。
- 粘包。
- 多次读取。
- 1 MiB 帧。
- 非法长度。
- 超限长度。
- USB 意外断开。
- 断开后 PendingRequest 清理。
- 重连后旧 Session 消息隔离。

### 24.5 序列化测试

验证：

- Request 序列化。
- Response 序列化。
- Null 字段。
- 缺失字段。
- 未知字段。
- 枚举。
- 自定义 Adapter。
- 字段名变化。
- R8 混淆后序列化正常。

### 24.6 代码生成测试

验证：

- Proxy 正确生成。
- Dispatcher 正确生成。
- Factory 正确生成。
- Registry 正确生成。
- Fingerprint 计算稳定。
- 增量编译正常。
- Debug / Release Variant 独立。
- R8 后正常运行。

### 24.7 稳定性测试

验证：

- 长时间 USB 连接。
- 连续断开和重连。
- 高频 RPC 压力。
- 内存泄漏。
- 线程泄漏。
- USB 资源泄漏。
- Session 释放。
- Runtime 重复初始化处理。

---

## 25. V2.2 设计决策汇总

本章汇总 V2.2 采用的具体设计选择（V2.1 决策中未变更的部分继续沿用）。

### 25.0 V2.2 新增与调整

| 编号 | 决策 |
|---|---|
| 25.66 | Host 端不写 `@HiUsbApp`，不配置注解处理器 |
| 25.67 | Proxy、Adapter、Fingerprint 与契约索引在 `hiusb-api` 编译期生成并随 AAR 发布 |
| 25.68 | `@HiUsbApp` 标注在 Service 实现类上，`services` 可省略并由父类推导 |
| 25.69 | 一个 APK 允许声明多个 App，`appId` 唯一；相同 `appId` 的实现类合并为一个 App |
| 25.70 | `getService(Class, appId)` 必须显式指定目标应用 |
| 25.71 | App ID 不参与 API Fingerprint |
| 25.72 | `Protocol.VERSION` 升到 2，V2.1 与 V2.2 不互通 |
| 25.73 | 内部接口拆分为 `HiUsbContract`（契约）与 `HiUsbAppRegistry`（应用注册表） |

### 25.1 RPC 协议

| 编号 | 决策 |
|---|---|
| 25.1 | 所有消息统一 Envelope |
| 25.2 | V1 不实现 HEARTBEAT |
| 25.3 | 不单独定义 ERROR 消息，错误通过 RESPONSE 返回 |
| 25.4 | Response 使用 SUCCESS、BUSINESS_ERROR、INVALID_REQUEST、APP_NOT_FOUND、METHOD_NOT_FOUND、INTERNAL_ERROR |
| 25.5 | RequestId 使用 UUID v4 |
| 25.6 | 超时从 Host 提交业务调用时开始计算，包含发送排队时间 |

### 25.2 RPC 并发与线程池

| 编号 | 决策 |
|---|---|
| 25.7 | Device 允许多个 RPC 并发执行 |
| 25.8 | 默认最大并发数为 4，支持全局配置，超过限制返回 BUSY |
| 25.9 | 同一 Service 的不同方法允许并发执行 |
| 25.10 | 使用固定 4 线程业务执行线程池，拒绝任务返回 BUSY |

### 25.3 Service 实例管理

| 编号 | 决策 |
|---|---|
| 25.11 | Service 实现类必须提供 public 无参构造器 |
| 25.12 | 一个 App 允许拥有多个 Service |
| 25.13 | Session 断开不强制终止业务任务，旧 Session 的结果丢弃 |
| 25.14 | 不强制生命周期接口，可选实现 AutoCloseable，Runtime 在释放实例时调用 close() |

### 25.4 API Fingerprint

| 编号 | 决策 |
|---|---|
| 25.15 | 支持 App 和 Service 两级 Fingerprint |
| 25.16 | 字段必填/可空属性纳入 Fingerprint |
| 25.17 | Moshi JSON 字段名纳入 Fingerprint |
| 25.18 | 枚举类型和枚举值纳入 Fingerprint |
| 25.19 | 严格匹配，不自动推断兼容性 |
| 25.74 | App 级 Fingerprint 由 `(serviceId → serviceFingerprint)` 集合计算，不含 App ID |

### 25.5 App Registry

| 编号 | 决策 |
|---|---|
| 25.20 | 一个 APK 可以声明多个 `@HiUsbApp`，`appId` 唯一 |
| 25.21 | 支持 App 启用和禁用 |
| 25.22 | Registry 增加 App 版本 |
| 25.23 | 不需要 App 图标 |
| 25.24 | APK 内只包含一个 Registry 实现（`HiUsbGeneratedApps`），内部承载多个 App |

### 25.6 Processor 与代码生成

| 编号 | 决策 |
|---|---|
| 25.25 | 统一生成包名 `com.newlandnpt.sdk.hiusb.generated` |
| 25.26 | 支持增量编译，契约与注册表按模块独立生成，不做跨模块聚合 |
| 25.27 | Debug / Release Variant 独立生成 Registry 和 Fingerprint |
| 25.28 | 不支持的 API 尽量在编译期报错 |
| 25.75 | 索引文件固定为 `contract.idx`、`app-contract.idx`、`apps.idx`，运行时通过 ClassLoader 资源查询 |

### 25.7 Moshi 序列化

| 编号 | 决策 |
|---|---|
| 25.29 | HiUsb Processor 校验模型，Moshi Codegen 生成 Adapter |
| 25.30 | 允许受控自定义 Adapter |
| 25.31 | Null 字段输出 null，接收端区分字段缺失和 null |
| 25.32 | 忽略未知字段，但 Fingerprint 仍严格匹配 |

### 25.8 Event

| 编号 | 决策 |
|---|---|
| 25.33 | V1 不开放 Event API |
| 25.34 | 未来优先考虑 Device → Host Event |

### 25.9 Host API

| 编号 | 决策 |
|---|---|
| 25.35 | 使用简单的 `HiUsbClient.create(context)` 创建方式 |
| 25.36 | 提供 `disconnect()` |
| 25.37 | 提供 `isConnected()` 和 `getConnectionState()` |
| 25.38 | 提供 USB 插拔监听 |
| 25.39 | Proxy 绑定 Session，断线后失效 |
| 25.40 | 提供 `release()`，与 disconnect 职责区分 |

### 25.10 Device API

| 编号 | 决策 |
|---|---|
| 25.41 | 推荐 ContentProvider 自动初始化 Runtime |
| 25.42 | SDK AAR 自动合并必要 Manifest 配置 |
| 25.43 | V1 默认不启动常驻 Service |
| 25.44 | 不承诺所有后台和锁屏环境始终保持连接 |

### 25.11 安全

| 编号 | 决策 |
|---|---|
| 25.45 | 推荐 Challenge-Response + HMAC，密钥管理必须配套设计 |
| 25.46 | 关键消息增加完整性保护，敏感数据根据部署要求加密 |
| 25.47 | 使用 Session 隔离、Challenge 和完整性验证防止重放 |
| 25.48 | 预留设备白名单 |
| 25.49 | 预留 App / Service / Method 级授权 |

### 25.12 错误码

| 编号 | 决策 |
|---|---|
| 25.50 | 采用 1000–8999 错误码区间划分 |
| 25.51 | 允许业务自定义错误码 |
| 25.52 | SDK 错误消息使用稳定英文标识，程序依赖错误码 |

### 25.13 Android 平台

| 编号 | 决策 |
|---|---|
| 25.53 | 最低 API Level 暂定 23 |
| 25.54 | Host 同时只允许一个 USB Session，多设备需要明确选择 |
| 25.55 | V1 以前台运行场景为主，后台增强能力后续设计 |

### 25.14 SDK 发布

| 编号 | 决策 |
|---|---|
| 25.56 | Host 和 Device 对外共用一个 SDK 版本 |
| 25.57 | V1 不需要 BOM |
| 25.58 | V1 暂不提供独立 Gradle Plugin |
| 25.59 | 优先发布到私有 Maven 仓库 |
| 25.60 | 最终对外只发布一个 AAR |

### 25.15 测试验收

| 编号 | 决策 |
|---|---|
| 25.61 | 至少准备 Host 和 Device 两台 Android 测试设备 |
| 25.62 | 并发测试覆盖默认 4 并发、BUSY、超时隔离和异常隔离 |
| 25.63 | USB 测试覆盖 10,000 条消息、半包粘包、1 MiB 帧、非法长度及断线重连 |
| 25.64 | 验证 Debug、Release、R8 和序列化 |
| 25.65 | 验证长连接、连续重连、压力和资源泄漏 |

---

## 26. V2.2 最终架构原则

HiUsb SDK V2.2 遵循以下核心原则：

1. **统一 SDK：** Host 和 Device 使用同一个 SDK，对外只发布一个 AAR。
2. **角色分离：** Host 和 Device 使用不同 API，但共享公共 API、RPC 协议和底层通信实现。
3. **契约共享：** Proxy、Adapter、API Fingerprint 与契约索引在 `hiusb-api` 编译期生成，两端共用同一份契约。
4. **Host 零配置：** Host 端不需要 `@HiUsbApp`，也不需要注解处理器，只负责连接与调用。
5. **App 由 Device 定义：** `appId` 由 Device 自定义，一个 APK 可注册多个 App，Host 在运行期按 `appId` 选择。
6. **RPC 统一：** 业务通信采用 Request / Response 模型。
7. **数据隔离：** 业务数据模型与 RPC 元数据分离。
8. **协议严格：** Protocol Version 和 API Fingerprint 严格校验，App ID 不参与指纹计算。
9. **连接隔离：** 每个 Session 独立管理请求和 Service 实例。
10. **错误统一：** 使用统一错误码和 Callback。
11. **资源统一：** USB 和硬件资源由 Runtime 管理。
12. **业务简单：** 业务开发者只关注 Request、Response、Service 定义与实现。
13. **可扩展：** 为 Event、流式传输、安全增强和后台运行能力预留扩展空间。

**HiUsb SDK 的核心定位：让 Android 双设备之间的 USB 通信，对业务开发者表现为简单、统一、可管理的远程 Java 方法调用。**