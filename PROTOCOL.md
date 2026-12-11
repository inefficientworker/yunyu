# 超星云盘 API（学校镜像）

从 `https://pan.istudy.szpu.edu.cn/` 当前登录页的前端脚本和真实请求还原。站点是超星云盘学校镜像（`isMirror=true`），前端版本 `20260616`。

本文只记录协议。Cookie、`enc`、`_token`、分享密码等密钥不要写进仓库。

## 站点

| 角色 | 域名 |
|---|---|
| 云盘 API / 页面 | `https://pan.istudy.szpu.edu.cn` |
| 对象存储（原图） | `https://cs.istudy.szpu.edu.cn` |
| 登录（超星 passport 镜像） | `https://passport.istudy.szpu.edu.cn` |
| 笔记 | `https://noteyd.istudy.szpu.edu.cn` |
| 小组 | `https://groupweb.chaoxing.com` |

云盘接口同源。登录 Cookie 的 `Domain` 是 `istudy.szpu.edu.cn`，pan / passport / cs 三个子域共享。响应 `Content-Type` 几乎都是 `text/html;charset=UTF-8`，body 仍是 JSON。

---

## 登录

未带会话访问云盘会 302：

```
GET https://pan.istudy.szpu.edu.cn/
→ 302 Location: https://passport.istudy.szpu.edu.cn/login?newversion=true&refer={原 URL 百分号编码}
```

`listres`、`preview/supported` 等同样跳登录页，`refer` 指回原请求。登录页是超星泛雅（fanya）模板，版本串 `OCS-4.11.82`，脚本 `/js/fanya/login.js`。

打开登录页会 `Set-Cookie`：`JSESSIONID`（HttpOnly，passport 自己的会话，扫码轮询要用）和 `route`（负载均衡）。这两项不是云盘会话。

密码登录成功：`{ "status": true, "url": "{解码后的 refer}" }`，浏览器跟 `url`。扫码成功：`{ "mes": "验证通过", "status": true }`，没有 `url`，页面自己跳回原来的 `refer`。失败是 `{ "status": false, "msg2": "用户名或密码错误" }`。弱密码会跳 `/v11/updateweakpwd`；双因子时 `containTwoFactorLogin=true`，再跳 `twoFactorLoginPCUrl`。

扫码成功时 `POST /getauthstatus/v2` 一次种下 13 个 Cookie，`Domain=.istudy.szpu.edu.cn`。里面已经包含云盘要用的四件套 `UID` / `vc3`（HttpOnly）/ `fid` / `_d`。名单见下节。

退出：

```
GET https://pan.istudy.szpu.edu.cn/pass/logout?refer={百分号编码的 pan 首页}
→ 302 https://passport.istudy.szpu.edu.cn/logout.html?refer=...
```

### 密码登录

```
POST https://passport.istudy.szpu.edu.cn/fanyalogin
Content-Type: application/x-www-form-urlencoded
```

| 字段 | 说明 |
|---|---|
| `fid` | 单位 ID。登录页默认 `-1`（不锁学校）；本站登录后 Cookie 里是学校 fid |
| `uname` | 手机号 / 超星号。`t=true` 时要 AES |
| `password` | 明文密码。`t=true` 时要 AES |
| `refer` | 回跳 URL，已百分号编码，例如 `https%3A%2F%2Fpan.istudy.szpu.edu.cn%2F` |
| `t` | 登录页固定 `true`，表示账号密码做了 AES |
| `forbidotherlogin` | 默认 `0` |
| `validate` | 滑块校验票，没有就空 |
| `doubleFactorLogin` | 默认 `0` |
| `independentId` / `independentNameId` | 默认 `0` |

AES（前端写死，用来把密码打成传输密文）：

- 算法：AES-128-CBC，PKCS7
- key = iv = UTF-8 `u2oh6Vu^HWe4_AES`（16 字节）
- 输出：密文的标准 Base64（只有 ciphertext，没有 OpenSSL `Salted__` 头）

`t=true` 时 `uname` 和 `password` 都加密。勾选「下次自动登录」把隐藏域 / Cookie `retainlogin` 设成 `2`（约 7 天）；不勾是 `1`（关浏览器即退出）。页面默认就是 `2`。

假账号实测：`{"msg2":"用户名或密码错误","status":false}`，只种 `JSESSIONID` 和 `route`。

### 扫码

学习通 App 扫的是官方 passport，不是学校镜像。客户端只要把 `/createqr` 的 PNG 显示出来，轮询仍打学校 `passport.istudy`。

1. `GET /login?newversion=true&refer=` → HTML 里隐藏域 `uuid`、`enc`；`Set-Cookie: JSESSIONID`（HttpOnly）、`route`。后面轮询必须带这两个。
2. 二维码图：`GET /createqr?uuid={uuid}&fid={fid}`（登录页 `fid=-1`），270×270 PNG。
3. 图里解出来是：

```
https://passport2.chaoxing.com/toauthlogin?uuid={uuid}&enc={qrEnc}&xxtrefer=&clientid=&type=0&mobiletip=
```

`qrEnc` 和页面隐藏域 `enc` 不是同一个值。轮询用隐藏域那个；客户端不必自己解图。
4. 每 2～3 秒（页面是 3 秒）`POST /getauthstatus/v2`，body：`enc`、`uuid`、`doubleFactorLogin`、`forbidotherlogin`（后两个登录页默认 `0`）。
5. 过期或出错：`POST /refreshQRCode` → `{ uuid, enc }`，再换 `/createqr`。页面大约 50 次轮询后显示「二维码已失效」。

`getauthstatus/v2` 字段 `type`：

| type | 含义 | 实测 |
|---|---|---|
| 3 | 未扫 | `{"mes":"未登录","type":"3","status":false}` |
| 4 | 已扫，等 App 确认 | 带 `nickname`、`uid`（数字 puid） |
| 6 | App 取消 | 页面 reload 换码 |
| 7 | 错误，`mes` 是文案 | 换码 |
| 2 | 二维码 / 会话失效 | 换码 |
| `status=true` | 成功 | `{"mes":"验证通过","status":true}`，同时 13 个 `Set-Cookie` |

成功这次种下的 Cookie：

| Cookie | HttpOnly | 过期大约 | 备注 |
|---|---|---|---|
| `fid` | 否 | 30 天 | 学校 ID |
| `xxtenc` | 否 | 30 天 | |
| `UID` | 否 | 7 天 | 云盘必需 |
| `vc3` | 是 | 7 天 | 云盘必需 |
| `_d` | 否 | 7 天 | 云盘必需 |
| `_uid` | 否 | 7 天 | 和 `UID` 同值 |
| `{fid}UID` / `{fid}enc` / `{fid}userinfo` | 否 | 7 天 | |
| `uf` | 否 | 7 天 | |
| `cx_p_token` | 否 | 7 天 | |
| `p_auth_token` | 是 | 7 天 | JWT |
| `DSSTASH_LOG` | 否 | 7 天 | 埋点 |

扫码响应里没有 `uname` / `fanyamoocs` / `tl` / `_dd{puid}`。只用刚种下的 `UID`+`vc3`+`fid`+`_d` 去 `GET pan/`，首页 200，能解析 `encstr` / `_token` / `rootdir`；`listres` 返回完整列表。空 `enc` 仍是 `{success:false,data:""}`。

### 短信验证码

入口：`/login?loginType=2`。发码前可先 `POST /num/booleanCode?key={phone}&type=1`（超限返回 `alert`），再 `POST /isPhoneExist?phone=`。

```
GET /num/phonecode?phone=&code=&type=1&needcode=&countrycode=&validate=&fid=
```

登录：

```
POST /fanyaloginbycode
```

Body：`fid`、`uname`（手机号明文）、`verCode`（AES 后再 URL 编码）、`refer`、`doubleFactorLogin`、`independentNameId`、`countrycode`。

图形验证码图：`GET /num/code`。

### 机构登录（学号）

入口：`/login?loginType=3&fid={学校fid}`。本镜像 `fid=1860`（深圳职业技术大学）。学校搜索：`GET /org/searchUnis?filter={校名}&product=44&type=`。

学号登录**强制**超星点选验证码。`validate` 空着提交会 `{status:true, type:1, mes:"验证码错误"}`（`status` 为 true 但 `type!=0` 仍是失败）。

验证码（`captcha.chaoxing.com`，`captchaId=GcXX5vewqE7DezKGlyvleKCnkTglvGpL`，`type=textclick`，`version=1.1.20`）：

1. `GET /captcha/get/conf?callback=cx_captcha_function&captchaId=` → `{ t, captchaId }`。`t` 是毫秒时间戳。
2. `captchaKey = md5(t + uuid)`，`uuid` 是版本 4 形态的 8-4-4-4-12 hex。
   `token = md5(t + captchaId + type + captchaKey) + ":" + (t+300000)`。
   `iv` 发 32 hex 即可。
3. `GET /captcha/get/verification/image?...&captchaKey=&token=&referer=&iv=`
   → `{ token, imageVerificationVo: { type:"textclick", originImage:"https://captcha-b.chaoxing.com/text/{32hex}.jpg", context:' "字" "字" "字"' } }`。图 320×160。
4. 按 `context` 顺序在图上点三个字，记录 `offsetX` / `offsetY`。
5. `GET /captcha/check/verification/result`
   Query：`captchaId`、`type`、`token`（第 3 步那个）、`textClickArr`（`[{"x","y"},…]` JSON）、`coordinate`（鼠标轨迹 JSON）、`runEnv=10`（WEB）、`version`、`t=a`（`isTrusted`）、`iv`。
   点对：`{error:0, msg:"ok", result:true, extraData:'{"validate":"validate_{captchaId}_{32hex}"}'}`。
   点错：`{error:0, msg:"ok", result:false}`。

然后：

```
POST https://passport.istudy.szpu.edu.cn/unitlogin
Content-Type: application/x-www-form-urlencoded
```

| 字段 | 说明 |
|---|---|
| `fid` | 学校 ID，本站 `1860` |
| `pid` | 默认 `-1` |
| `uname` / `password` | `t=true` 时同样 AES |
| `refer` | 与密码登录相同 |
| `t` | `true` |
| `validate` | 上一步的 `validate_…` 票 |
| `hidecompletephone` | `0` |
| `doubleFactorLogin` / `forbidotherlogin` / `independentId` / `independentNameId` | 默认 `0` |

成功实测：`{ "status": true, "type": 0, "url": "{refer}" }`，一次种 14 个 Cookie（扫码那 13 个再加 `uname`）。`UID`+`vc3`+`fid`+`_d` 可 `listres`，根目录 14 项，`fileinfo` 也通。

`type==1` 是账号/验证码错误（可能再出 `/num/code` 图形码）；`type==2` 要去完善信息。

第三方：`GET /oauth2/qq`、`/oauth2/weixin`（本页 `showthird=0`，按钮是藏着的）。

---

## 鉴权

登录完成后，云盘要两样东西：会话 Cookie，以及首页 HTML 注入的 `enc` / `_token`。

客户端顺序：拿 Cookie → `GET /` 解析 inline 的 `encstr`、`_token`、`currentPuid`、`rootdir`、`currentFid` → 再调 API。

### 云盘真正用到的 Cookie

消融实测，下面四个一起带，`listres` / 首页 / 建夹 / 批量下载签名 都通：

| Cookie | HttpOnly | 作用 |
|---|---|---|
| `UID` | 否 | 用户 puid。缺了直接 302 去 passport |
| `vc3` | **是** | 超星会话。缺了同样 302 去 passport |
| `fid` | 否 | 学校 / 单位 ID。缺了 302 到 `/pass/logout`（Cookie 组合不完整） |
| `_d` | 否 | 登录时间戳（毫秒）。缺了同样 302 到 `/pass/logout` |

`{fid}UID` 替不了 `UID`。`document.cookie` 看不到 `vc3`，脚本客户端必须从登录响应的 `Set-Cookie` 里收。

缺 Cookie 的云盘请求只 302，不带 JSON 错误体；顺手会种一个 host-only 的 `route`。

### 登录后还会出现、云盘用不上的 Cookie

一次真实已登录请求里一共 18 个名字。下面这些拿掉以后 `listres` 仍返回完整列表：

`uname`、`_uid`、`uf`、`xxtenc`、`cx_p_token`、`p_auth_token`、`{fid}UID`、`{fid}enc`、`{fid}userinfo`、`DSSTASH_LOG`、`fanyamoocs`、`_dd{puid}`、`route`、`tl`。

补充：

| Cookie | HttpOnly | 备注 |
|---|---|---|
| `p_auth_token` | 是 | JWT，`alg=HS256`，payload `{ uid, loginTime, exp }`。`exp` 是登录时间 + 7 天（秒）。页面 JS 变量 `p_auth_token` 是空串，请求头 `p-auth-token` 也是空的；云盘不靠它 |
| `cx_p_token` | 否 | 32 hex，Cookie 和 `window.cx_p_token` 同源。前端建夹会放进 POST body；本镜像缺省或填错仍创建成功 |
| `_uid` | 否 | 和 `UID` 同值的副本 |
| `uname` | 否 | 学号 / 登录名 |
| `uf` / `xxtenc` / `{fid}enc` / `{fid}userinfo` | 否 | 超星其它产品用的加密资料 |
| `DSSTASH_LOG` | 否 | 埋点：`C_*-UN_*-US_{puid}-T_{loginTime}` |
| `fanyamoocs` | 是 | 泛雅产品标记 |
| `_dd{puid}` | 是 | 最近访问时间戳 |
| `route` | 否 | 负载均衡，host-only，无过期 |
| `tl` | 否 | 与「下次自动登录」一起出现 |

`fid` / `uname` / `xxtenc` 的过期大约 30 天；`UID` / `vc3` / `_d` / `p_auth_token` 等大约 7 天（和「下次自动登录」一致）；`route` 是浏览器会话。

### 页面注入（`GET /` 的 inline script）

服务端按会话写进首页，前端不计算。同一会话连续两次打开首页，`encstr` 和 `_token` 不变。

| 变量 | 用途 |
|---|---|
| `currentPuid` | 用户数字 ID，等于 Cookie `UID` |
| `rootdir` | 根目录资源 ID（19 位十进制字符串） |
| `currentFid` | 单位 / 学校 fid，等于 Cookie `fid` |
| `encstr` | 列表接口的 `enc`，32 hex |
| `_token` | 文件详情、容量、上传签名，32 hex |
| `cx_p_token` | 见上，来自 Cookie |
| `p_auth_token` | 本页为空串 |
| `yunpanDomainName` | 云盘 origin |
| `pAnanasDomainName` | 对象存储 origin |
| `isMirror` | 镜像站为 `true` |

`enc` 和 `_token` 是能力凭证，和 Cookie 分工不同：

| 凭证 | 接口 | 实测 |
|---|---|---|
| Cookie 四件套 + `enc=encstr` | `GET /opt/listres` | 缺 Cookie 跳登录；`enc` 空或乱填返回 `{ "success": false, "data": "" }` |
| `_token`（query） | `GET /api/fileinfo`、`GET /api/fldsize`、`GET /pcuserpanUpload/generateUploadUrl` | 只带 `_token`、不带 Cookie 也 200。缺 `_token` 返回 `{ "result": false, "msg": "您的ip：… 不被允许访问" }` |
| `encryptedId` | 单文件下载 | 见第 11 节，不靠 Cookie |
| Cookie 四件套 | 首页 HTML、建夹、`getMd5Enc`、批量 zip、`preview/supported` | 要登录会话 |

前端封装 `yunpanAjax`：jQuery `$.ajax`，默认 JSON + `application/x-www-form-urlencoded`，每次带请求头 `p-auth-token`（本页值为空）。

19 位资源 ID 超过 JS `Number.MAX_SAFE_INTEGER`。JSON 数字字段（如 `/api/fileinfo` 的 `resid`）会丢精度，一律用字符串：`id` / `residstr`。

## 资源模型

### `type` / `isfile`

| type | isfile | 含义 |
|---|---|---|
| 1 | true | 普通文件 |
| 2 | false | 普通文件夹 |
| 3 / 11 | true | 其它文件形态 |
| 4 | false | 共享文件夹 |
| `> 100000000` | | 收藏等特殊资源 |
| `100000019` | | 收藏文件，细节在 `extinfo` |

### 列表项（`/opt/listres`）

```json
{
  "id": "114514",
  "encryptedId": "48位hex",
  "objectId": "32位hex，对象存储键",
  "crc": "32位hex",
  "puid": 191980,
  "name": "文件.txt",
  "type": 1,
  "isfile": true,
  "filesize": 2698,
  "suffix": "txt",
  "uploadDate": 时间戳,
  "modifyDate": 时间戳,
  "istome": false,
  "isshare": false,
  "shareid": 0,
  "topsort": 0,
  "sort": 51,
  "resTypeValue": 1,
  "preview": "https://pan.../preview/showpreview_{id}.html?v=&enc=&wps=",
  "folderPreview": "https://pan.../preview/preview_{id}.html?appid=&nonce=&timestamp=&edit=0&fileid=&signature=",
  "thumbnail": "https://pan.../thumbnail/origin/{objectId}?type=document",
  "isImg": false,
  "isOffice": true,
  "disableOpt": false
}
```

镜像站原图：`{pAnanasDomainName}/star3/origin/{objectId}.png`。

### `/api/fileinfo` 字段不同

同一资源会返回 `resid`（数字，会丢精度）、`residstr`（字符串）、`restype`（如 `RES_TYPE_YUNPAN_FILE` / `RES_TYPE_YUNPAN_FOLDER`）、`pantype`（`USER_PAN`）、`size`（不是 `filesize`）。客户端以 `residstr` 为准。

## 通用响应

两套成功字段混用：

- `/opt/*` 多数：`{ "success": true, "msg": "...", "data": ... }`
- `/pcuserpan*`、`/api/*`、分享：`{ "result": true, "code": 2, "newCode": 200001, "msg": "...", "data": ... }`

`newCode`：`200001` 成功，`200013` 资源不适用，`200020` 未实名。

---

## API

Base：`https://pan.istudy.szpu.edu.cn`  
未特别说明时带 Cookie 四件套 `UID` + `vc3` + `fid` + `_d`。`listres` 另外要 `enc`；`fileinfo` / `fldsize` / 上传签名另外要 `_token`。

### 1. 列目录 / 搜索

```
GET /opt/listres
```

Query：

| 参数 | 说明 |
|---|---|
| `puid` | 当前用户 puid；进「共享给我」时改成对方 puid |
| `shareid` | 普通盘 `0` |
| `parentId` | 目录 ID，根目录用 `rootdir` |
| `page` | 从 1 起 |
| `size` | 页面默认 60 |
| `enc` | 页面 `encstr` |
| `filterType` | 空=全部；`doc` 等为类型过滤（会跨子目录） |
| `orderField` | `default` / `name` / 页面排序值 |
| `orderType` | `desc` / `asc` |
| `searchValue` | 可选，当前目录搜索 |

响应：

```json
{ "list": [ /* 见上 */ ], "totalCount": 14 }
```

**实测：** 根目录 14 项；`searchValue=chip` 命中文件夹 `chip2`；`filterType=doc&orderField=name` 返回 66 个文档。

### 2. 只列子文件夹（移动弹窗树）

```
POST /opt/listfolder
Content-Type: application/x-www-form-urlencoded
```

Body：`parentId={folderId}`

响应：`{ "success": true, "data": [ { ..., "hasChild": false } ] }`

比 `listres` 多 `hasChild`，不含文件。

### 3. 文件 / 文件夹详情

```
GET /api/fileinfo?fleids={id}&puid={puid}&_token={_token}&showShareInfo=true
```

`fleids` 可逗号拼接。响应 `{ result, data: [ ... ] }`。

文件夹模式另有：`GET /pcuserpan/folder/fileinfo?residEnc=&puidEnc=`（当前页 `folderMode` 未开）。

### 4. 目录占用

```
GET /api/fldsize?puid={puid}&fldid={id}&_token={_token}
```

响应：`{ "result": true, "size": 67 }`（字节）。

### 5. 新建文件夹

个人盘根/普通目录：

```
POST /opt/newRootfolder
```

Body：

| 参数 | 说明 |
|---|---|
| `parentId` | 父目录 ID |
| `name` | 文件夹名 |
| `selectDlid` | `onlyme` 仅自己；`allperson` 共享夹 |
| `newfileid` | 新建填 `0`；把已有夹改成共享夹时填原 ID |
| `cx_p_token` | 页面 token |
| `folderType` | 移动弹窗里建夹用 `private` |

响应：`{ "success": true, "msg": "创建成功", "data": { id, encryptedId, name, type: 2, ... } }`

在「共享给我」的目录下建夹：

```
POST /opt/newfolder
```

Body：`name, parentId, puid`（对方 puid）, `cx_p_token`。

**实测：** `newRootfolder` + `newfolder` 都返回带 `id`/`encryptedId` 的文件夹对象。

### 6. 重命名

```
POST /opt/rename
```

Body：`name, resid, encryptedId, puid`

文件会把后缀拼回去（`name + "." + suffix`）。响应 `data.name` 是最终名。

共享盘走 `POST /api/sarepan/rename`（源码拼写就是 `sarepan`）。

**实测：** 文件夹重命名返回 `success` + 更新后的对象。

### 7. 移动

```
POST /opt/moveres
```

Body：

- `folderid`：`{目标目录ID}_{目标puid}`
- `resids`：源资源 ID，多个逗号拼接

响应：`{ "success": true, "msg": "移动成功", "data": [] }`

### 8. 删除

```
POST /opt/delres
```

Body（多项都用逗号拼接）：

| 参数 | 说明 |
|---|---|
| `resids` | 资源 ID |
| `puids` | 对应 puid |
| `encryptedids` | 对应 `encryptedId` |
| `resourcetype` | `0` 普通，`1` 共享给我，`2` 我分享的 |

响应：`{ "success": true, "msg": "删除成功", "data": ["id1", "id2"] }`

删除后进回收站（前端文案），不是物理抹掉。

### 9. 置顶

```
POST /opt/setupTop?parentId={parentId}&fileinfoId={id}
POST /opt/cancalTop?parentId={parentId}&fileinfoId={id}
```

路径就是 `cancal`。响应：`{ "result": true, "msg": "操作成功" }`。置顶后 `topsort > 0`。

### 10. 预览能力表

```
GET /preview/supported
```

响应：`{ "docx": { "ft": "doc", "pt": "Office" }, "mp4": { "ft": "video", "pt": "Video" }, ... }`

`pt`：`Office` / `Pdf` / `Text` / `Image` / `Audio` / `Video` / `PackageFile` / `Que`。

打开文件用列表里已签好的 URL，不必再签：

- `/preview/showpreview_{id}.html?v=&enc=&wps=`
- `/preview/preview_{id}.html?appid=&nonce=&timestamp=&edit=0&fileid=&signature=`
- `/thumbnail/origin/{objectId}?type=document`

### 11. 下载

单文件是两跳。`encryptedId` 就是这个文件的下载凭证，**不需要 Cookie**。

**第 1 跳：换对象存储签名 URL**

```
GET /download/downloadFileV2
  ?fleid={id}
  &puid={puid}
  &currentFolderId={当前目录ID}
  &encryptedId={encryptedId}
  &p_auth_token=
  &auditRecordIdEnc=
```

实测：`302`，`Content-Length: 0`，

```
Location: https://cs.istudy.szpu.edu.cn/download/{objectId}?at_={毫秒时间戳}&ak_={32hex}&ad_={32hex}&fn={文件名}
```

`objectId` 和列表项里的 `objectId` 一致。`ak_` / `ad_` / `at_` 是对象存储签名，不要当长期密钥存。

**第 2 跳：拉文件**

```
GET https://cs.istudy.szpu.edu.cn/download/{objectId}?at_=&ak_=&ad_=&fn=
```

实测：

```
HTTP/1.1 200
Content-Type: application/octet-stream;charset=utf-8
Content-Length: 36
Accept-Ranges: bytes
Content-Range: bytes=0-35/36
Content-Disposition: attachment; filename=_panapi_dl.txt;filename*=utf-8''_panapi_dl.txt
```

body 就是原文件。`Range: bytes=0-10` 返回 `206` 和对应切片。

客户端跟 302 即可，例如：

```bash
curl -L 'https://pan.istudy.szpu.edu.cn/download/downloadFileV2?fleid=...&puid=...&currentFolderId=...&encryptedId=...'
```

页面 `fetch` / XHR 会失败：跨域 302 变成 `opaqueredirect`，对 `cs.istudy` 的 CORS 预检 `OPTIONS` 返回 405。前端用隐藏 iframe（`$.fileDownload`）走导航下载。Go / curl 没有这个问题。

共享盘单文件：`GET /newpcsharepan/downloadFileV2`（未实测，参数同名）。

**批量打包（要登录 Cookie）**

```
POST /pcsharepan/getMd5Enc
  resids={id,id}  puids={puid,puid}
```

响应：`{ "result": true, "Md5Enc": "32位hex" }`。源码用 GET，本镜像 GET 是 405，POST 可用。无 Cookie 会 403。

```
POST /opt/batchdownload_{Md5Enc}
  resids  puids  p_auth_token  auditRecordIdEnc
```

登录后实测：`200`，`Content-Type: application/octet-stream`，`Content-Disposition: attachment;filename={毫秒时间戳}.zip`。无 Cookie 会 302 到 `passport.istudy.szpu.edu.cn/login`。

共享盘：`POST /pcsharepan/batchdownload_{Md5Enc}`。

下载文件夹前会：

```
GET /opt/getSubFoldCount?puid=&fileInfoId=&encryptedId=
```

有子目录时 `{ "result": false, "totalSize": 0 }`，页面提示改用客户端。空目录 `{ "result": true, "totalSize": N }`。

### 12. 上传

先检查资格：

```
GET /pcuserpan/checkUserCertifyAndUnit
```

`{ "result": true, "newCode": 200001, "msg": "操作成功" }` 才能上传。`200020` 要实名。

限额：

```
GET /opt/getLimitFlow?encryptHex=&signId=
```

`{ "uploadFlag": true, "filesize": 2147483648 }`（2GiB）。空文件拒绝。

拖文件夹时先建路径映射：

```
POST /pcuserpan/buildUploadFolder
  pathArray=JSON字符串数组
  fldid={父目录}
  _token={_token}
```

响应：`{ "result": true, "data": { "dir/sub": "新目录ID" } }`。

然后拿签名 URL：

```
GET /pcuserpanUpload/generateUploadUrl
  ?puid=&folderUpload=false&fldid=&_token=&fid=
```

响应：

```json
{
  "result": true,
  "msg": "操作成功",
  "uploadUrl": "/v2/pcuserpanUpload/uploadUserFile?appid=&nonce=&timestamp=&fid=&prdid=&puid=&fldid=&folderUploadFile=&_token=&uploadtype=&signature="
}
```

再 `POST multipart/form-data`，字段名 `file`。并发上限 5。

**实测上传 13 字节 txt：**

```json
{
  "result": true,
  "msg": "上传成功",
  "data": {
    "residstr": "example",
    "name": "_panapi_probe.txt",
    "size": 13,
    "objectId": "32位hex",
    "restype": "RES_TYPE_YUNPAN_FILE",
    "suffix": "txt",
    "preview": "https://pan.../preview/showpreview_{id}.html?..."
  }
}
```

注意用 `residstr`，不要用数字 `resid`。

共享给我的目录：`POST /pcuserpanUpload/uploadFileToShare`。  
共享盘：`GET /newpcsharepan/generateSharePanUploadUrl`，上传 `/upload/sarepan`。

秒传（源码，未实测）：

```
POST /opt/createfilenew
multipart: size, fn, file0, file1, fldid, puid, fid, _token, shareId
```

`file0`/`file1` 是文件头尾两块。`newCode==200001` 秒传成功，`200004` 走普通上传，`200005` 重复文件。

### 13. 分享

```
POST /share/create
```

Body：

| 参数 | 说明 |
|---|---|
| `resids` | 资源 ID，可逗号拼接 |
| `type` | `SHARE_NORMAL` 公开；`SHARE_WITH_PASSWORD` 加密；`SHARE_APP` 发给指定人 |
| `vt` | `VT_FOREVER` / `VT_ONE_MONTH` / `VT_ONE_WEEK` / `VT_ONE_DAY` |
| `topuids` | 仅 `SHARE_APP`，选中的用户 |

公开分享实测：

```json
{
  "result": true,
  "data": {
    "shareid": 866908,
    "name": "_panapi_probe.txt",
    "type": "SHARE_NORMAL",
    "restype": "RES_TYPE_YUNPAN_SHARE",
    "begin": 1792997532000,
    "end": 1793083932000,
    "weburl": "https://pan.istudy.szpu.edu.cn/share/info/{sharestr}"
  }
}
```

加密分享多 `password`。发给人时先选联系人：

```
POST /share/linkman
  d={部门id}  page=1  size=1000
```

`data[]`：`{ pic, name, uname, u, puid }`。`SHARE_APP` 的 `topuids` 用这里的 `u`。部门树写在分享页 inline 的 `depts`。

分享范围页：`GET /pcuserpan/shareScope?resid=&shareId=`。

### 14. 权限 / 空间 / 最近使用

```
GET /pcuserpan/hasUserPermissionForData?folderId={id}
```

`data.currentUserIsOwner`、`data.hasUserPermissionForData`。`msg` 即使成功也可能带「你没有权限」文案，以 boolean 为准。

```
GET /pcuserpan/getClearSpaceData
```

重复文件分组，元素含 `resid, name, objectId, filesize, filePath, smartChoose`。清理：`GET/页面 /pcuserpan/clearSpace`。

```
GET /api/blackboard/writeRecentlyUsed?puid=&resid=&encryptedId=&operationType=
```

`operationType`：打开/下载/重命名等。响应 `{ result: true, msg: "操作成功" }`。

收藏文件：`GET /pcuserpan/getExtFileInfo?resid=`。普通文件返回 `{ result: false, newCode: 200013 }`。

### 15. 转发（页面 iframe，未实测提交）

| 路径 | 用途 |
|---|---|
| `/forward/forward?resids=` | 转发面板 |
| `/forward/forwardSearch?resid=` | 搜索转发目标 |
| `/forward/getForwardQrcode?resid=` | 二维码 |
| `/forward/forwardRoster?resid=` | 通讯录 |
| `/forward/forwardChat?resid=` | 聊天 |
| `/forward/forwardGroup?resid=` | 小组 |
| `/forward/forwardBookNote?resid=` | 笔记 |

### 16. 共享盘前缀

当前页 `isSharePan=false`。共享盘把个人盘路径换成：

| 个人盘 | 共享盘 |
|---|---|
| `/pcuserpan/upload` | 仍打开上传页，URL 不同 |
| `/download/downloadFileV2` | `/newpcsharepan/downloadFileV2` |
| `/pcuserpan/createFolder` | `/newpcsharepan/createFolder` |
| `/pcuserpan/rename` | `/newpcsharepan/rename` |
| `/pcuserpan/move` | `/newpcsharepan/move` |
| `/opt/batchdownload_{md5}` | `/pcsharepan/batchdownload_{md5}` |
| | `/newpcsharepan/copy` |
| | `/newpcsharepan/saveToUserPan` |
| | `/newpcsharepan/downloadAudit` |

---

## 调用顺序

```
未登录 GET pan.../  → 302 passport.../login?refer=
  POST /fanyalogin 或 POST /unitlogin（学号要先拿 captcha validate）
  或扫码 /getauthstatus/v2，或 /fanyaloginbycode
  Set-Cookie: UID, vc3, fid, _d, …（Domain=istudy.szpu.edu.cn）
  跟 JSON.url 回 pan
        │
GET /   解析 encstr、_token、currentPuid、rootdir、currentFid
  GET /preview/supported
  GET /opt/listres?puid&parentId=rootdir&enc=encstr
        │
        ├─ 进文件夹     改 parentId，再 listres
        ├─ 搜索         listres + searchValue
        ├─ 类型过滤     listres + filterType
        ├─ 打开文件     用 list 里的 preview / folderPreview
        ├─ 下载         GET /download/downloadFileV2
        ├─ 建夹         POST /opt/newRootfolder
        ├─ 重命名       POST /opt/rename
        ├─ 移动         POST /opt/listfolder → POST /opt/moveres
        ├─ 删除         POST /opt/delres
        ├─ 分享         POST /share/create
        └─ 上传
              GET  /pcuserpan/checkUserCertifyAndUnit
              GET  /opt/getLimitFlow
              POST /pcuserpan/buildUploadFolder      （文件夹）
              GET  /pcuserpanUpload/generateUploadUrl
              POST /v2/pcuserpanUpload/uploadUserFile  multipart file
              或 POST /opt/createfilenew               （秒传）
```

## 已实测 / 仅源码

| 接口 | 状态 |
|---|---|
| 未登录 `GET /`、`GET /opt/listres` → 302 passport | 实测 |
| `POST /fanyalogin` 假账号 | 实测 `status=false` |
| `POST /unitlogin` 学号 + 点选验证码 | 实测 `type=0` + 14 个 `Set-Cookie`；四件套可 `listres` |
| `captcha.chaoxing.com` conf / image / check | 实测 textclick；`validate` 空则 unitlogin `type=1`「验证码错误」 |
| `GET /createqr`、`POST /getauthstatus/v2` 扫码全流程 | 实测：未扫 `type=3` → 已扫 `type=4` → 确认后 `status=true` + 13 个 `Set-Cookie`；四件套可 `listres` |
| Cookie 消融（四件套 / 其余可省） | 实测 |
| `enc` 空或错误 → `listres` `{success:false}` | 实测 |
| `_token` 单独调 `fileinfo` / `fldsize` / `generateUploadUrl` | 实测；缺 `_token` 报 IP 不允许 |
| `GET /opt/listres`（含搜索、filterType） | 实测 |
| `GET /preview/supported` | 实测 |
| `GET /api/fileinfo` | 实测 |
| `GET /api/fldsize` | 实测 |
| `POST /opt/listfolder` | 实测 |
| `POST /opt/newRootfolder` | 实测 |
| `POST /opt/newfolder` | 实测 |
| `POST /opt/rename` | 实测 |
| `POST /opt/moveres` | 实测 |
| `POST /opt/delres` | 实测 |
| `POST /opt/setupTop` / `cancalTop` | 实测 |
| `GET /pcuserpan/checkUserCertifyAndUnit` | 实测 |
| `GET /opt/getLimitFlow` | 实测 |
| `POST /pcuserpan/buildUploadFolder` | 实测 |
| `GET /pcuserpanUpload/generateUploadUrl` | 实测 |
| `POST /v2/pcuserpanUpload/uploadUserFile` | 实测 |
| `POST /share/create` | 实测 |
| `POST /share/linkman` | 实测 |
| `POST /pcsharepan/getMd5Enc` | 实测 |
| `GET /pcuserpan/hasUserPermissionForData` | 实测 |
| `GET /pcuserpan/getClearSpaceData` | 实测 |
| `GET /api/blackboard/writeRecentlyUsed` | 实测 |
| `GET /opt/getSubFoldCount` | 实测 |
| `GET /download/downloadFileV2` → 302 → `cs.istudy.../download/{objectId}` | 实测；无 Cookie，body 与上传原文一致 |
| `GET` 对象 URL + `Range` | 实测 `206` |
| `POST /opt/batchdownload_{md5}` | 实测登录后 `200` zip；无 Cookie 跳登录页 |
| `POST /opt/createfilenew` | 源码 |
| `POST /fanyaloginbycode`、`GET /num/phonecode` | 源码 |
| `GET /org/searchUnis` | 源码 |
| 转发 `/forward/*` | 源码 |
| 共享盘 `/newpcsharepan/*` | 源码（当前页不是共享盘） |

