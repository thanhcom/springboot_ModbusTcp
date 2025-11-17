# Spring Boot Modbus TCP Service

## 1. Giới thiệu

Dự án này cung cấp một **Spring Boot service** để giao tiếp với các thiết bị Modbus TCP. Các tính năng chính:

- Kết nối nhiều thiết bị Modbus TCP cùng lúc.
- Đọc dữ liệu Holding Register, Input Register, Coils và Discrete Inputs.
- Viết Single Coil, Multiple Coils, Float32 Register.
- Cache dữ liệu đọc từ thiết bị để giảm tải mạng và tăng tốc độ truy xuất.
- Tự động refresh cache theo khoảng thời gian cấu hình (default: 10 giây).
- Xử lý trường hợp thiết bị offline: trả về `0` hoặc `false`.

## 2. Cấu hình

File `application.yml`:

```yaml
modbus:
  cache-interval: 10 # thời gian cache (giây)
```

`cache-interval` có thể thay đổi theo nhu cầu để refresh dữ liệu nhanh hoặc giảm tải.

## 3. API

Tất cả API đều gọi qua endpoint:

```
POST http://<host>:8080/modbus/call
```

### 3.1 Body JSON

```json
{
  "host": "192.168.1.19",
  "port": 502,
  "unitId": 1,
  "function": "<function_name>",
  "address": 0,
  "quantity": 5,
  "valueFloat": 12.34,          // chỉ dùng cho writeFloat
  "valueBoolean": true,         // chỉ dùng cho writeSingleCoil
  "valuesBoolean": [true,false] // chỉ dùng cho writeMultipleCoils
}
```

- `host`: địa chỉ IP thiết bị Modbus.
- `port`: cổng Modbus TCP (thường 502).
- `unitId`: Modbus unit ID.
- `function`: tên chức năng Modbus (`readHolding`, `readInput`, `readCoils`, `readDiscrete`, `writeSingleCoil`, `writeMultipleCoils`, `writeFloat`).
- `address`: địa chỉ bắt đầu thanh ghi hoặc coil.
- `quantity`: số lượng thanh ghi hoặc coil cần đọc.

### 3.2 Hàm đọc cache

- `readHolding` → đọc Holding Register.
- `readInput` → đọc Input Register.
- `readCoils` → đọc Coils.
- `readDiscrete` → đọc Discrete Inputs.

**Ví dụ:**
```json
{
  "host":"192.168.1.19",
  "port":502,
  "unitId":1,
  "function":"readHolding",
  "address":0,
  "quantity":5
}
```
**Response:**
```json
{
  "data": [123, 456, 0, 0, 0]
}
```
> Lưu ý: nếu thiết bị offline, trả về `[0,0,...]` hoặc `[false,false,...]` tùy loại dữ liệu.

### 3.3 Hàm ghi dữ liệu

- `writeSingleCoil` → ghi 1 coil.
- `writeMultipleCoils` → ghi nhiều coil.
- `writeFloat` → ghi Float32 vào 2 thanh ghi liên tiếp.

**Ví dụ writeSingleCoil:**
```json
{
  "host":"192.168.1.19",
  "port":502,
  "unitId":1,
  "function":"writeSingleCoil",
  "address":0,
  "valueBoolean":true
}
```
**Response:**
```json
{
  "success": true
}
```

**Ví dụ writeFloat:**
```json
{
  "host":"192.168.1.19",
  "port":502,
  "unitId":1,
  "function":"writeFloat",
  "address":10,
  "valueFloat":12.34
}
```
**Response:**
```json
{
  "success": true
}
```

## 4. Cache và Scheduler

- Dữ liệu đọc được **cache** trong service.
- Scheduler tự động refresh cache theo khoảng thời gian `cache-interval`.
- Khi đọc cache từ client, dữ liệu trả về luôn nhanh mà không cần gọi Modbus trực tiếp.
- Nếu thiết bị **offline**, cache vẫn được trả về với giá trị `0` hoặc `false`.

## 5. Hỗ trợ nhiều thiết bị

- Mỗi thiết bị sẽ có **kết nối riêng** trong `clientCache`.
- Cache cũng riêng biệt theo `host:port:unitId:address:qty:type`.
- Có thể add nhiều thiết bị và nhiều loại đọc khác nhau cùng lúc.

## 6. Thử nghiệm với Postman

1. Chọn `POST` → URL: `http://localhost:8080/modbus/call`
2. Body → `raw` → `JSON`
3. Ví dụ đọc Holding Register:
```json
{
  "host":"192.168.1.19",
  "port":502,
  "unitId":1,
  "function":"readHolding",
  "address":0,
  "quantity":5
}
```
4. Nhấn Send → nhận dữ liệu từ cache.
5. Ghi dữ liệu (writeSingleCoil / writeMultipleCoils / writeFloat) tương tự.

---

**Kết luận:** Dự án này giúp quản lý nhiều thiết bị Modbus TCP một cách hiệu quả, giảm tải mạng, cache dữ liệu, đồng thời đảm bảo phản hồi ngay cả khi thiết bị offline.

