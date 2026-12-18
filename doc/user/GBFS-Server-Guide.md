# Hướng dẫn xây dựng server GBFS cho OpenTripPlanner

Tài liệu này hướng dẫn xây dựng một server **GBFS** (General Bikeshare Feed
Specification) cho hệ thống xe đạp thuê có trạm cố định, để OpenTripPlanner
(OTP) có thể hiển thị trạm, số xe còn lại và lập lộ trình `BIKE_RENTAL`.

Phạm vi là **GBFS 2.3**, phù hợp nhất cho một server xe đạp thuê thường
(`BICYCLE` + `HUMAN`). Mã nguồn OTP hiện tại cũng có hỗ trợ một phần cho GBFS
1.x và 3.0, nhưng không nên trộn cấu trúc field giữa các phiên bản.

Nguồn chuẩn:

- [GBFS specification](https://github.com/MobilityData/gbfs/blob/master/gbfs.md)
- [GBFS 2.3 JSON schemas](https://github.com/MobilityData/gbfs-json-schema/tree/master/v2.3)

## 1. GBFS khác GTFS

GTFS mô tả mạng bus/metro: tuyến, điểm dừng và lịch chạy. GBFS mô tả phương
tiện chia sẻ: trạm xe, xe khả dụng và chỗ trả xe. Không đưa các file GBFS vào
GTFS ZIP và không thêm trạm xe đạp vào `gtfs.json`.

OTP chỉ cần URL của file discovery `gbfs.json`; từ đó nó tự tìm và tải các feed
con.

```mermaid
flowchart LR
  OTP["OTP vehicle-rental updater"] --> G["gbfs.json"]
  G --> S["system_information.json"]
  G --> I["station_information.json"]
  G --> T["station_status.json"]
  I --> M["VehicleRentalStation"]
  T --> M
```

## 2. Endpoint tối thiểu

Với hệ thống có trạm cố định, server nên công khai các endpoint sau qua HTTPS:

| Endpoint | Tần suất thay đổi | Vai trò |
|---|---:|---|
| `/gbfs/gbfs.json` | khi thay đổi URL/feed | discovery manifest |
| `/gbfs/system_information.json` | ít | danh tính mạng xe đạp |
| `/gbfs/station_information.json` | ít | vị trí và sức chứa trạm |
| `/gbfs/station_status.json` | realtime | số xe, chỗ trống, trạng thái thuê/trả |

`vehicle_types.json` là tùy chọn nếu toàn bộ xe là xe đạp thường. Nó trở thành
cần thiết khi server khai báo nhiều loại xe trong `vehicle_types_available`
(ví dụ xe thường và e-bike).

Mỗi phản hồi phải là JSON UTF-8 hợp lệ, có HTTP `200`, không yêu cầu đăng nhập,
và có thể truy cập từ máy chạy OTP. Nên dùng `Content-Type:
application/json; charset=utf-8`.

## 3. Envelope chung của GBFS 2.3

Phần lớn feed 2.3 dùng cùng một envelope:

```json
{
  "last_updated": 1763000000,
  "ttl": 60,
  "version": "2.3",
  "data": {}
}
```

| Field | Kiểu | Ý nghĩa |
|---|---|---|
| `last_updated` | integer | Unix timestamp tính bằng **giây** của lần dữ liệu thay đổi gần nhất. |
| `ttl` | integer | Số giây client có thể cache trước lần tải lại tiếp theo. Đặt `60` cho status; `3600` cho dữ liệu tĩnh là hợp lý. |
| `version` | string | Luôn là `"2.3"` trong toàn bộ feed của server này. |
| `data` | object | Payload riêng của từng feed. |

Không tạo timestamp bằng milliseconds. Ví dụ Java: `Instant.now().getEpochSecond()`.

## 4. `gbfs.json` — manifest bắt buộc

OTP được cấu hình một URL duy nhất trỏ đến file này. Dưới `data`, key `en` là
ngôn ngữ của feed; có thể dùng `vi` hoặc công bố cả hai ngôn ngữ nếu nội dung
được bản địa hóa.

```json
{
  "last_updated": 1763000000,
  "ttl": 0,
  "version": "2.3",
  "data": {
    "vi": {
      "feeds": [
        {
          "name": "system_information",
          "url": "https://bikeshare.example.vn/gbfs/system_information.json"
        },
        {
          "name": "station_information",
          "url": "https://bikeshare.example.vn/gbfs/station_information.json"
        },
        {
          "name": "station_status",
          "url": "https://bikeshare.example.vn/gbfs/station_status.json"
        }
      ]
    }
  }
}
```

| Field | Bắt buộc | Giải thích |
|---|---|---|
| `data.<language>` | Có | Nhóm các URL theo mã ngôn ngữ BCP-47 như `vi` hoặc `en`. |
| `feeds` | Có | Danh sách feed mà client có thể tải. |
| `feeds[].name` | Có | Tên chuẩn: `system_information`, `station_information`, `station_status`, hoặc `vehicle_types`. |
| `feeds[].url` | Có | URL tuyệt đối HTTPS của feed tương ứng. |

Khi dùng `language: "vi"` trong updater OTP, manifest phải có key `vi`. Nếu
không cấu hình `language`, OTP chọn ngôn ngữ đầu tiên trong manifest.

## 5. `system_information.json` — nhận diện hệ thống

OTP cần feed này để tạo `VehicleRentalSystem`. `system_id` phải ổn định giữa
các lần chạy; OTP dùng nó làm network mặc định nếu `router-config.json` không
ghi đè field `network`.

```json
{
  "last_updated": 1763000000,
  "ttl": 86400,
  "version": "2.3",
  "data": {
    "system_id": "hanoi-bike-share",
    "language": "vi",
    "name": "Hà Nội Bike Share",
    "short_name": "HN Bike",
    "operator": "HapiGo",
    "timezone": "Asia/Ho_Chi_Minh",
    "url": "https://bikeshare.example.vn"
  }
}
```

| Field | Bắt buộc | OTP sử dụng | Giải thích |
|---|---|---|---|
| `system_id` | Có | Có | ID duy nhất, không đổi của toàn mạng. Không dùng tên hiển thị làm ID. |
| `language` | Có | Gián tiếp | Ngôn ngữ mặc định của dữ liệu text. |
| `name` | Có | Có | Tên hiển thị hệ thống. |
| `short_name` | Không | Có | Tên rút gọn. |
| `operator` | Không | Có | Đơn vị vận hành. |
| `timezone` | Có | Không trực tiếp | IANA timezone, ví dụ `Asia/Ho_Chi_Minh`. |
| `url` | Không | Có | Website hệ thống. |

## 6. `station_information.json` — model tĩnh của trạm

Feed này chỉ thay đổi khi mở/đóng trạm, đổi tên, di chuyển hoặc đổi sức chứa.
Mọi trạm ở đây phải có một record cùng `station_id` trong `station_status.json`.

```json
{
  "last_updated": 1763000000,
  "ttl": 3600,
  "version": "2.3",
  "data": {
    "stations": [
      {
        "station_id": "HN_001",
        "name": "Trạm Hồ Gươm",
        "lat": 21.028511,
        "lon": 105.854444,
        "capacity": 20,
        "short_name": "Ho Guom",
        "address": "Đinh Tiên Hoàng, Hoàn Kiếm, Hà Nội",
        "rental_methods": ["key", "transitcard"],
        "is_virtual_station": false
      }
    ]
  }
}
```

### Field của model `StationInformation`

| Field | Kiểu | Bắt buộc | Ý nghĩa / quy tắc |
|---|---|---:|---|
| `station_id` | string | Có | ID duy nhất, ổn định. Ví dụ `HN_001`. Không tái sử dụng cho vị trí khác. |
| `name` | string | Có | Tên công khai của trạm. OTP bỏ qua record thiếu tên. |
| `lat` | number | Có | Vĩ độ WGS84, từ `-90` đến `90`. |
| `lon` | number | Có | Kinh độ WGS84, từ `-180` đến `180`. OTP bỏ qua record thiếu tọa độ. |
| `capacity` | integer | Khuyến nghị | Tổng số vị trí tại trạm. Với trạm dock-based thường bằng xe + chỗ trống + chỗ hỏng. |
| `short_name` | string | Không | Mã/tên rút gọn cho màn hình nhỏ. |
| `address` | string | Không | Địa chỉ của trạm. |
| `cross_street` | string | Không | Ngã tư/địa điểm gần trạm. |
| `region_id` | string | Không | Liên kết tới `system_regions.json` nếu server có feed này. |
| `post_code` | string | Không | Mã bưu chính. |
| `rental_methods` | string[] | Không | Các cách mở khóa/thanh toán, ví dụ `key`, `creditcard`, `phone`, `transitcard`, `account_number`, `app`. |
| `is_virtual_station` | boolean | Không | `true` khi là điểm trả/nhận ảo, không phải một dock vật lý. |
| `station_area` | object | Không | Đa giác GeoJSON mô tả khu vực trạm ảo. |
| `parking_type` | string | Không | Kiểu đỗ xe theo enum GBFS. |
| `contact_phone` | string | Không | Số liên hệ trạm. |
| `rental_uris` | object | Không | Deep-link web/Android/iOS đến màn hình thuê xe. OTP giữ lại các URI này. |

### Mapping vào model OTP

OTP map record này vào
`org.opentripplanner.service.vehiclerental.model.VehicleRentalStation`:

| GBFS | `VehicleRentalStation` |
|---|---|
| `station_id` | `id: FeedScopedId(network, station_id)` |
| `name` | `name` |
| `lat`, `lon` | `latitude`, `longitude` |
| `capacity` | `capacity` |
| `rental_uris` | `rentalUris` |

## 7. `station_status.json` — model realtime của trạm

Feed này quyết định trạm nào OTP có thể dùng để thuê hoặc trả xe. Dữ liệu không
nên cũ quá 5 phút; với vận hành thực tế nên cập nhật 30–60 giây.

```json
{
  "last_updated": 1763000060,
  "ttl": 60,
  "version": "2.3",
  "data": {
    "stations": [
      {
        "station_id": "HN_001",
        "num_bikes_available": 12,
        "num_bikes_disabled": 1,
        "num_docks_available": 7,
        "num_docks_disabled": 0,
        "is_installed": true,
        "is_renting": true,
        "is_returning": true,
        "last_reported": 1763000060
      }
    ]
  }
}
```

### Field của model `StationStatus`

| Field | Kiểu | Bắt buộc | Ý nghĩa / tác động trong OTP |
|---|---|---:|---|
| `station_id` | string | Có | Phải khớp chính xác với `station_information`. |
| `num_bikes_available` | integer >= 0 | Có | Số xe hoạt động có thể thuê. Khi `useAvailabilityInformation=true`, giá trị `0` khiến OTP không chọn trạm để lấy xe. |
| `num_bikes_disabled` | integer >= 0 | Có | Xe hỏng/không cho thuê; không tính vào xe khả dụng. |
| `num_docks_available` | integer >= 0 | Có | Số chỗ trống có thể trả xe. Giá trị `0` khiến OTP không chọn trạm trả xe. |
| `num_docks_disabled` | integer >= 0 | Có | Chỗ dock không sử dụng được. |
| `is_installed` | boolean | Có | Trạm đã được cài đặt/hoạt động vật lý. |
| `is_renting` | boolean | Có | `false` cấm thuê xe từ trạm, dù vẫn còn xe. OTP map vào `isRenting`. |
| `is_returning` | boolean | Có | `false` cấm trả xe tại trạm, dù còn chỗ. OTP map vào `isReturning`. |
| `last_reported` | integer | Có | Unix timestamp giây của dữ liệu riêng trạm này. |
| `vehicle_types_available` | array | Không | Số xe theo từng `vehicle_type_id`; dùng khi có nhiều loại xe. |
| `vehicle_docks_available` | array | Không | Số dock chấp nhận từng loại xe; dùng khi có nhiều loại xe. |

Với xe đạp thuê thường, luôn bảo đảm các bất biến sau:

```text
num_bikes_available >= 0
num_docks_available >= 0
num_bikes_available + num_docks_available + num_bikes_disabled + num_docks_disabled <= capacity
```

Hai giá trị đầu không cần cộng đúng bằng `capacity` trong mọi trường hợp vì có
thể có dock bảo trì hoặc dữ liệu vận hành chưa đồng bộ. Tuy vậy, chênh lệch lớn
và kéo dài nên được coi là lỗi dữ liệu.

### Mapping realtime vào OTP

OTP kết hợp status với station có cùng ID và cập nhật các field:

| GBFS | `VehicleRentalStation` |
|---|---|
| `num_bikes_available` | `vehiclesAvailable` |
| `num_bikes_disabled` | `vehiclesDisabled` |
| `num_docks_available` | `spacesAvailable` |
| `num_docks_disabled` | `spacesDisabled` |
| `is_renting` | `isRenting` |
| `is_returning` | `isReturning` |

Nếu một trạm có trong `station_information` nhưng vắng trong `station_status`,
OTP giữ trạm nhưng đánh dấu dữ liệu không realtime; không nên dựa vào hành vi
này để xử lý trạm lỗi.

## 8. `vehicle_types.json` — chỉ khi cần nhiều loại xe

Nếu chỉ có xe đạp thường, có thể bỏ feed này. OTP mặc định hiểu số xe trong
`num_bikes_available` là `BICYCLE` + `HUMAN`.

Khi cần phân biệt xe thường, e-bike hoặc cargo bike, công bố `vehicle_types.json`
và dùng ID đó trong `station_status.vehicle_types_available`.

```json
{
  "last_updated": 1763000000,
  "ttl": 86400,
  "version": "2.3",
  "data": {
    "vehicle_types": [
      {
        "vehicle_type_id": "standard-bike",
        "form_factor": "bicycle",
        "propulsion_type": "human"
      }
    ]
  }
}
```

Ví dụ bổ sung số xe theo loại vào một status:

```json
{
  "station_id": "HN_001",
  "num_bikes_available": 12,
  "num_bikes_disabled": 0,
  "num_docks_available": 8,
  "num_docks_disabled": 0,
  "is_installed": true,
  "is_renting": true,
  "is_returning": true,
  "last_reported": 1763000060,
  "vehicle_types_available": [
    { "vehicle_type_id": "standard-bike", "count": 12 }
  ]
}
```

`vehicle_type_id` trong `vehicle_types_available` phải tồn tại trong
`vehicle_types.json`; nếu không OTP ghi log và bỏ qua loại xe không nhận diện.

## 9. Cấu hình OTP

Thêm **một phần tử** sau vào mảng `updaters` hiện có trong
`router-config.json`; không thay thế các MQTT updater cho bus/metro.

```json
{
  "type": "vehicle-rental",
  "sourceType": "gbfs",
  "url": "https://bikeshare.example.vn/gbfs/gbfs.json",
  "network": "hanoi-bike-share",
  "language": "vi",
  "frequency": "1m",
  "startupRetryPeriod": "5m",
  "rentalPickupTypes": ["station"],
  "geofencing": {
    "enabled": false
  }
}
```

Và trong `routingDefaults`:

```json
{
  "bicycle": {
    "rental": {
      "useAvailabilityInformation": true
    }
  }
}
```

`useAvailabilityInformation: true` là phần quan trọng: OTP chỉ lập tuyến qua
trạm có `num_bikes_available > 0` để thuê và `num_docks_available > 0` để trả.

## 10. Luồng cập nhật nên triển khai

1. Đồng bộ trạng thái dock/xe từ database, thiết bị IoT hoặc hệ thống vận hành.
2. Tạo snapshot nhất quán trong database hoặc cache.
3. Render `station_status.json` từ **một snapshot**; không truy vấn từng trạm
   trong lúc đang render vì tổng số xe có thể mâu thuẫn.
4. Cập nhật `last_reported` của từng trạm và `last_updated` của feed.
5. Trả HTTP 200 JSON. OTP tải lại theo `frequency` của updater và TTL của feed.

Không xóa trạm khỏi `station_information.json` chỉ vì hết xe tạm thời. Giữ trạm
và đặt `num_bikes_available: 0`; xóa chỉ khi trạm không còn công khai/không còn
tồn tại.

## 11. Checklist trước khi kết nối OTP

- [ ] Mọi URL trong `gbfs.json` là URL tuyệt đối và OTP truy cập được.
- [ ] Tất cả feed cùng `version: "2.3"`.
- [ ] `system_id` không thay đổi giữa các lần deploy.
- [ ] Mỗi `station_id` là duy nhất trong `station_information.json`.
- [ ] Mỗi trạm information có đúng một status cùng ID.
- [ ] `lat`/`lon` đúng WGS84, không đảo vị trí.
- [ ] Tất cả count là số nguyên không âm.
- [ ] `station_status.json` cập nhật tối đa 60 giây/lần trong vận hành bình thường.
- [ ] `useAvailabilityInformation` được bật trong OTP.
- [ ] Không đặt xác thực bắt buộc trên các URL mà OTP phải tải, trừ khi đã cấu hình `headers` trong updater.

## 12. Lỗi thường gặp

| Hiện tượng | Nguyên nhân thường gặp | Cách khắc phục |
|---|---|---|
| OTP không thấy trạm nào | Thiếu `station_information` hoặc `station_status` trong manifest | Công bố cả hai feed với đúng `name` chuẩn. |
| OTP thấy trạm nhưng không đề xuất thuê | `num_bikes_available = 0` hoặc `is_renting = false` | Kiểm tra status realtime. |
| OTP không cho trả xe | `num_docks_available = 0` hoặc `is_returning = false` | Đồng bộ số dock trống/trạng thái trả xe. |
| OTP bỏ qua một trạm | Thiếu `station_id`, `name`, `lat` hoặc `lon` | Bổ sung field bắt buộc và kiểm tra kiểu dữ liệu. |
| Không lấy được feed | URL placeholder, DNS/TLS lỗi hoặc server yêu cầu token | Dùng HTTPS public; nếu bắt buộc, cấu hình HTTP header trong updater. |
| Sai loại xe | `vehicle_type_id` không tồn tại trong `vehicle_types.json` | Giữ ID nhất quán giữa hai feed. |

## 13. Model thực tế trong OTP

OTP không có domain model tách riêng tên `StationInfo` và `StationStatus`.
Hai feed được map và hợp nhất vào:

```text
VehicleRentalStation
├── static: id, name, latitude, longitude, capacity, rentalUris
└── realtime: vehiclesAvailable, spacesAvailable,
             isRenting, isReturning, realTimeData
```

Loại xe là model riêng `RentalVehicleType`. Với xe đạp thuê thường không khai
báo `vehicle_types.json`, OTP dùng kiểu mặc định `BICYCLE` + `HUMAN`.

