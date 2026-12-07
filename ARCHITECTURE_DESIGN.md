# Thiết Kế Hệ Thống E-Learning Microservices (Phiên Bản Tinh Gọn 3 Core Services)

> [!NOTE]
> Kiến trúc được tinh gọn còn **3 Microservice nghiệp vụ cốt lõi nhất** kết hợp với **Eureka Server**, **API Gateway**, **Redis** (Cache + Xử lý giữ chỗ), **PostgreSQL** (Database-per-Service) và **Apache Kafka** (Event-Driven). Phù hợp để triển khai thực tế, dễ bảo trì nhưng vẫn đảm bảo đầy đủ bài toán chịu tải cao và xử lý đồng thời (concurrency).

---

## 1. Tổng Quan Kiến Trúc & Các Module Cốt Lõi

### 1.1. 3 Microservice Nghiệp Vụ Cốt Lõi (Core Business Modules)

| STT | Tên Service | Trách nhiệm chính | Database (PostgreSQL) |
| :--- | :--- | :--- | :--- |
| 1 | `identity-service` | Đăng ký, đăng nhập, cấp phát & làm mới JWT, quản lý hồ sơ người dùng và phân quyền RBAC (`STUDENT`, `INSTRUCTOR`, `ADMIN`). | `identity_db` |
| 2 | `course-service` | Quản lý danh mục, khóa học, chương/bài giảng (Section/Lesson), giới hạn sĩ số (`max_students`) cho các khóa học Live/Cohort và cung cấp dữ liệu Catalog tối ưu qua Redis Cache. | `course_db` |
| 3 | `order-enrollment-service` | Giỏ hàng, tạo đơn hàng, tích hợp thanh toán, **xử lý giữ chỗ (Seat Reservation)** khi checkout, ghi danh khóa học (`Enrollment`) và lưu tiến độ học tập. | `order_enrollment_db` |

### 1.2. Hạ Tầng Bổ Sung & Công Nghệ Cốt Lõi

1. **Eureka Server (`eureka-server`)**:
   - Đóng vai trò **Service Registry & Discovery**. Toàn bộ `api-gateway` và 3 core services sẽ tự đăng ký (register) địa chỉ IP/Port và gửi heartbeat định kỳ về Eureka.
   - Cho phép giao tiếp nội bộ qua tên logic (ví dụ: `lb://course-service`) kết hợp Load Balancing (Spring Cloud LoadBalancer) mà không cần hardcode IP.
2. **API Gateway (`api-gateway`)**:
   - Điểm vào duy nhất cho Client. Tra cứu danh sách instance từ Eureka Server, thực hiện Rate Limiting (dựa trên Redis), xác thực JWT Token (gọi hoặc dùng chung public key của `identity-service`) trước khi định tuyến request.
3. **Redis (Cache & Concurrency Control)**:
   - **Tối ưu Cache (Cache-Aside)**: Cache danh sách khóa học phổ biến, chi tiết khóa học (`course:{id}`), và Token Blacklist (khi user logout).
   - **Xử lý giữ chỗ (Seat Reservation)**: Với các khóa học giới hạn chỗ (Live Class / Bootcamp / Flash-sale slot), sử dụng **Redisson Distributed Lock** kết hợp **Atomic Counter (`DECR`)** và **Key có TTL (15 phút)** để chống bán quá số lượng (Overselling) khi nhiều học viên thanh toán cùng lúc.
4. **PostgreSQL (Database-per-Service)**:
   - 3 database độc lập (`identity_db`, `course_db`, `order_enrollment_db`), không dùng Foreign Key chéo database.
5. **Apache Kafka (Event-Driven Communication)**:
   - Giao tiếp bất đồng bộ giữa các service thông qua các Topic: `course.events`, `order.events`, `seat.events`.

---

## 2. Luồng Phân Tích Nghiệp Vụ & Sơ Đồ SRS

### 2.1. Sơ đồ Use Case Tổng Quát

```mermaid
flowchart LR
    Guest(["Khách (Guest)"])
    Student(["Học viên (Student)"])
    Instructor(["Giảng viên (Instructor)"])
    Admin(["Quản trị viên (Admin)"])

    subgraph Identity ["identity-service"]
        UC1["Đăng ký / Đăng nhập (JWT)"]
        UC2["Quản lý tài khoản & Phân quyền"]
    end

    subgraph Course ["course-service"]
        UC3["Xem & Tìm kiếm khóa học (Redis Cache)"]
        UC4["Tạo & Quản lý nội dung khóa học"]
        UC5["Cấu hình giới hạn chỗ & Kiểm duyệt"]
    end

    subgraph OrderEnroll ["order-enrollment-service"]
        UC6["Giữ chỗ & Thanh toán khóa học"]
        UC7["Học bài giảng & Lưu tiến độ"]
    end

    Guest --> UC1
    Guest --> UC3
    Student --> UC1
    Student --> UC3
    Student --> UC6
    Student --> UC7
    Instructor --> UC1
    Instructor --> UC4
    Admin --> UC2
    Admin --> UC5
```

### 2.2. Luồng Nghiệp Vụ Trọng Tâm: Giữ Chỗ Bằng Redis, Thanh Toán & Ghi Danh Qua Kafka (Sequence Diagram)

Luồng này giải quyết bài toán **Race Condition** (nhiều người cùng mua suất cuối cùng) bằng Redis và đảm bảo tính nhất quán dữ liệu giữa `order-enrollment-service` và `course-service` qua Kafka.

```mermaid
sequenceDiagram
    autonumber
    actor Student as Học viên
    participant GW as API Gateway
    participant OrderEnroll as order-enrollment-service
    participant Redis as Redis (Lock & Hold)
    participant Course as course-service
    participant PayGW as Cổng Thanh Toán
    participant Kafka as Apache Kafka

    Student->>GW: POST /api/v1/orders (courseId)
    GW->>OrderEnroll: Định tuyến qua Eureka (lb://order-enrollment-service)
    OrderEnroll->>Course: REST/Feign: Kiểm tra giá & sĩ số khóa học
    Course-->>OrderEnroll: Trả về price, isLimitedSlot, availableSlots

    rect rgb(240, 248, 255)
        Note over OrderEnroll,Redis: Xử lý giữ chỗ (Seat Reservation - 15 phút)
        OrderEnroll->>Redis: Acquire Distributed Lock (lock:course:{id})
        OrderEnroll->>Redis: Kiểm tra & DECR course:slots:{id}
        alt Hết chỗ (slots < 0)
            OrderEnroll->>Redis: INCR lại slots & Release Lock
            OrderEnroll-->>Student: 409 Conflict (Khóa học đã hết chỗ)
        else Còn chỗ
            OrderEnroll->>Redis: SET seat:hold:{orderId} (TTL = 900s)
            OrderEnroll->>Redis: Release Lock
        end
    end

    OrderEnroll->>OrderEnroll: Lưu Order (status = PENDING) vào order_enrollment_db
    OrderEnroll->>PayGW: Tạo link thanh toán
    OrderEnroll-->>Student: Trả về Payment URL (Giữ chỗ trong 15 phút)

    alt Thanh toán thành công trước 15 phút
        PayGW-->>OrderEnroll: Webhook IPN (Success)
        OrderEnroll->>OrderEnroll: Cập nhật Order = PAID & Tạo Enrollment (ACTIVE)
        OrderEnroll->>Redis: DEL seat:hold:{orderId} (Xác nhận giữ chỗ thành công)
        OrderEnroll->>Kafka: Publish OrderPaidEvent (courseId, userId)
        Kafka->>Course: Consume OrderPaidEvent -> Tăng enrolled_count trong course_db
    else Hết 15 phút chưa thanh toán (Timeout / Hủy)
        Note over OrderEnroll,Redis: Scheduled Job hoặc Redis Keyspace Notification
        OrderEnroll->>OrderEnroll: Cập nhật Order = EXPIRED
        OrderEnroll->>Redis: INCR course:slots:{id} (Hoàn trả chỗ trống)
        OrderEnroll->>Kafka: Publish OrderExpiredEvent
    end
```

### 2.3. Luồng Tối Ưu Đọc & Đồng Bộ Cache Với Redis + Kafka (Activity Diagram)

Áp dụng mô hình **Cache-Aside** để giảm tải cho PostgreSQL ở `course-service`, kết hợp Kafka để tự động làm mới Cache khi dữ liệu thay đổi.

```mermaid
flowchart TD
    Req(["Client gọi GET /api/v1/courses/{id}"]) --> CheckRedis{"Kiểm tra Key course:{id} trong Redis?"}
    CheckRedis -- "Cache Hit" --> ReturnCache["Trả về dữ liệu JSON từ Redis (< 5ms)"]
    CheckRedis -- "Cache Miss" --> QueryDB["Truy vấn PostgreSQL (course_db)"]
    QueryDB --> Exists{"Khóa học tồn tại?"}
    Exists -- "Không" --> Return404["Trả về 404 Not Found (Cache null ngắn hạn chống Cache Penetration)"]
    Exists -- "Có" --> SaveRedis["Lưu vào Redis với TTL (vd: 30 phút)"]
    SaveRedis --> ReturnDB["Trả về dữ liệu cho Client"]

    Update(["Giảng viên cập nhật khóa học"]) --> UpdateDB["Cập nhật PostgreSQL (course_db)"]
    UpdateDB --> PubKafka["Publish CourseUpdatedEvent lên Kafka"]
    PubKafka --> Invalidate["Consumer xóa Key course:{id} trong Redis (Cache Eviction)"]
```

### 2.4. Sơ Đồ Trạng Thái Giữ Chỗ & Đơn Hàng (State Diagram)

```mermaid
stateDiagram-v2
    [*] --> PENDING_HOLD: Tạo đơn & Giữ chỗ thành công trên Redis (TTL 15p)
    PENDING_HOLD --> PAID_ENROLLED: Thanh toán thành công (Xác nhận chỗ & Ghi danh)
    PENDING_HOLD --> EXPIRED: Quá 15 phút không thanh toán (Redis hoàn trả slot)
    PENDING_HOLD --> CANCELLED: Học viên chủ động hủy (Redis hoàn trả slot)
    PAID_ENROLLED --> REFUNDED: Admin hoàn tiền (Thu hồi Enrollment & Hoàn trả slot)
    EXPIRED --> [*]
    CANCELLED --> [*]
    REFUNDED --> [*]
```

---

## 3. Thiết Kế Lược Đồ Quan Hệ Thực Thể (ERD - PostgreSQL)

### 3.1. `identity_db` (thuộc `identity-service`)

```mermaid
erDiagram
    USERS {
        uuid id PK
        varchar email UK
        varchar password_hash
        varchar full_name
        varchar avatar_url
        varchar status
        timestamp created_at
    }
    ROLES {
        int id PK
        varchar name UK "STUDENT, INSTRUCTOR, ADMIN"
    }
    USER_ROLES {
        uuid user_id FK
        int role_id FK
    }
    REFRESH_TOKENS {
        uuid id PK
        uuid user_id FK
        varchar token UK
        timestamp expires_at
        boolean revoked
    }

    USERS ||--o{ USER_ROLES : has
    ROLES ||--o{ USER_ROLES : assigned_to
    USERS ||--o{ REFRESH_TOKENS : owns
```

### 3.2. `course_db` (thuộc `course-service`)

```mermaid
erDiagram
    CATEGORIES {
        uuid id PK
        varchar name
        varchar slug UK
    }
    COURSES {
        uuid id PK
        uuid instructor_id "Logical FK -> identity_db"
        uuid category_id FK
        varchar title
        varchar slug UK
        text description
        numeric price
        boolean is_limited_slot "Co gioi han si so hay khong"
        int max_students "Tong so cho toi da"
        int enrolled_count "So hoc vien da thanh toan"
        varchar status "DRAFT, PUBLISHED, ARCHIVED"
        timestamp updated_at
    }
    SECTIONS {
        uuid id PK
        uuid course_id FK
        varchar title
        int sort_order
    }
    LESSONS {
        uuid id PK
        uuid section_id FK
        varchar title
        varchar video_url
        int duration_seconds
        boolean is_preview
        int sort_order
    }

    CATEGORIES ||--o{ COURSES : contains
    COURSES ||--o{ SECTIONS : has
    SECTIONS ||--o{ LESSONS : includes
```

### 3.3. `order_enrollment_db` (thuộc `order-enrollment-service`)

```mermaid
erDiagram
    ORDERS {
        uuid id PK
        uuid user_id "Logical FK -> identity_db"
        varchar order_code UK
        numeric total_amount
        varchar status "PENDING, PAID, EXPIRED, CANCELLED, REFUNDED"
        timestamp hold_expires_at "Thoi han giu cho (15 phut)"
        timestamp created_at
    }
    ORDER_ITEMS {
        uuid id PK
        uuid order_id FK
        uuid course_id "Logical FK -> course_db"
        numeric price_at_purchase
    }
    PAYMENTS {
        uuid id PK
        uuid order_id FK
        varchar provider "VNPAY, MOMO, STRIPE"
        varchar transaction_ref UK
        numeric amount
        varchar status "INIT, SUCCESS, FAILED"
        timestamp paid_at
    }
    ENROLLMENTS {
        uuid id PK
        uuid user_id "Logical FK -> identity_db"
        uuid course_id "Logical FK -> course_db"
        uuid order_id FK
        varchar status "ACTIVE, COMPLETED, REVOKED"
        numeric progress_percent
        timestamp enrolled_at
    }
    LESSON_PROGRESS {
        uuid id PK
        uuid enrollment_id FK
        uuid lesson_id "Logical FK -> course_db"
        boolean is_completed
        int last_watched_second
        timestamp updated_at
    }
    OUTBOX_EVENTS {
        uuid id PK
        varchar aggregate_type
        uuid aggregate_id
        varchar event_type
        jsonb payload
        boolean published
        timestamp created_at
    }

    ORDERS ||--o{ ORDER_ITEMS : contains
    ORDERS ||--o{ PAYMENTS : paid_by
    ORDERS ||--o{ ENROLLMENTS : grants
    ENROLLMENTS ||--o{ LESSON_PROGRESS : tracks
```

---

## 4. Mô Hình Kiến Trúc Tổng Thể Các Service

Sơ đồ kiến trúc đầy đủ thể hiện sự kết hợp giữa **Eureka Server**, **API Gateway**, **3 Core Services**, **Redis**, **PostgreSQL** và **Apache Kafka**.

```mermaid
flowchart TB
    Client["Web / Mobile Clients"]

    subgraph EdgeLayer ["Tầng Điều Hướng & Khám Phá Dịch Vụ"]
        GW["API Gateway (Spring Cloud Gateway - JWT Filter & Rate Limit)"]
        Eureka["Eureka Server (Service Registry & Discovery)"]
    end

    subgraph CoreServices ["3 Microservices Cốt Lõi"]
        Identity["identity-service (Auth, Users, RBAC)"]
        Course["course-service (Catalog, Lessons, Slots)"]
        OrderEnroll["order-enrollment-service (Orders, Seat Hold, Enrollment, Progress)"]
    end

    subgraph SharedInfra ["Hạ Tầng Cache & Event Bus"]
        Redis[("Redis Cluster (Course Cache, JWT Blacklist, Seat Hold Lock/TTL)")]
        Kafka[("Apache Kafka (order.events, course.events)")]
    end

    subgraph PostgresLayer ["Tầng Dữ Liệu PostgreSQL (Database-per-Service)"]
        DB_ID[("PostgreSQL: identity_db")]
        DB_Course[("PostgreSQL: course_db")]
        DB_Order[("PostgreSQL: order_enrollment_db")]
    end

    ExternalPay["Payment Gateway (VNPay / MoMo / Stripe)"]

    Client --> GW
    GW -. "Tra cứu địa chỉ Service" .-> Eureka
    Identity -. "Register & Heartbeat" .-> Eureka
    Course -. "Register & Heartbeat" .-> Eureka
    OrderEnroll -. "Register & Heartbeat" .-> Eureka

    GW --> Identity
    GW --> Course
    GW --> OrderEnroll

    OrderEnroll -- "Kiểm tra giá & sĩ số (Feign/gRPC)" --> Course

    Identity --> DB_ID
    Course --> DB_Course
    OrderEnroll --> DB_Order

    GW --> Redis
    Identity --> Redis
    Course --> Redis
    OrderEnroll --> Redis

    OrderEnroll -- "Publish: OrderPaidEvent, OrderExpiredEvent" --> Kafka
    Course -- "Publish: CourseUpdatedEvent" --> Kafka
    Kafka -- "Consume: OrderPaidEvent" --> Course
    Kafka -- "Consume: CourseUpdatedEvent (Evict Cache)" --> Course

    OrderEnroll --> ExternalPay
```
