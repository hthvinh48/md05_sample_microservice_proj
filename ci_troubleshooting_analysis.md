# Phân tích mã lỗi thất bại và khắc phục sự cố CI (`notification-service`)

## 1. Tóm tắt sự cố
- **Dịch vụ gặp lỗi:** `notification-service` (hệ thống QuickBite)
- **Giai đoạn lỗi:** Bước build trong pipeline CI trên GitHub Actions
- **Thông báo lỗi (Log):**
  ```text
  UnsupportedClassVersionError: class file has been compiled by a more recent version of the Java Runtime (class file version 65.0), this version of the Java Runtime only recognizes class file versions up to 61.0
  ```

---

## 2. Phân tích nguyên nhân gốc rễ (Root Cause Analysis)

### 2.1. Bối cảnh xảy ra `UnsupportedClassVersionError` trong pipeline CI
`java.lang.UnsupportedClassVersionError` xảy ra khi **Java Runtime (JVM)** đang thực thi chương trình ở phiên bản cũ hơn so với phiên bản **JDK/trình biên dịch (`javac`)** đã tạo ra các tệp bytecode (`.class` hoặc tệp `.jar` đóng gói sẵn).

Trong luồng CI của `notification-service`:
- Mã nguồn hoặc các thành phần/thư viện được biên dịch ở chuẩn **Java 21** (tạo ra bytecode có phiên bản `65.0`).
- Tuy nhiên, môi trường thực thi của runner trên GitHub Actions tại thời điểm chạy job lại đang sử dụng **Java 17** (chỉ hỗ trợ đọc bytecode tối đa ở phiên bản `61.0`).
- Khi JVM 17 cố gắng nạp các lớp được biên dịch bởi Java 21, cơ chế kiểm tra tương thích của JVM từ chối thực thi và làm thất bại bước build trên CI.

### 2.2. Vai trò của số hiệu "Class File Version" và bảng ánh xạ phiên bản
Mỗi tệp `.class` sau khi biên dịch đều lưu thông tin **major version** ở phần header để JVM xác định mức độ tương thích ngược:
- JVM hỗ trợ các tệp `.class` có major version **nhỏ hơn hoặc bằng** phiên bản của chính nó.
- Nếu major version của tệp `.class` **lớn hơn** mức JVM hỗ trợ, lỗi `UnsupportedClassVersionError` sẽ phát sinh ngay lập tức.

Thông tin ánh xạ này được quy định chính thức trong tài liệu **Java Virtual Machine Specification (JVMS)** của Oracle / OpenJDK (mục *The class File Format*):

| Phiên bản Java (JDK) | Major Class File Version | Ghi chú |
| :--- | :--- | :--- |
| Java 8 | `52.0` | LTS |
| Java 11 | `55.0` | LTS |
| **Java 17** | **`61.0`** | LTS (Phiên bản runtime trên CI đang chạy) |
| **Java 21** | **`65.0`** | LTS (Phiên bản dùng để biên dịch code) |

**Kết luận từ số hiệu trong log:**
- **`65.0`:** Bytecode được biên dịch bởi **Java 21**.
- **`61.0`:** Môi trường chạy trên CI chỉ đang nhận diện được tối đa **Java 17**.

### 2.3. Tại sao lỗi không xuất hiện trên máy local nhưng lại xảy ra trên GitHub Actions?
Sự khác biệt cốt lõi nằm ở **sự lệch môi trường (Environment Drift)** giữa máy phát triển cá nhân và runner CI:
1. **Trên máy cá nhân của lập trình viên:** Máy đã được cài đặt sẵn **JDK 21** làm môi trường mặc định. Quá trình biên dịch (`javac`) và quá trình chạy build tool (Gradle/Maven) đều sử dụng cùng một phiên bản JDK 21 (`65.0` khớp với `65.0`), nên không có xung đột.
2. **Trên GitHub Actions:** Mỗi job chạy trên một máy ảo/runner tách biệt (ví dụ `ubuntu-latest`) và phụ thuộc hoàn toàn vào cấu hình trong file workflow (`.github/workflows/ci.yml`). Khi file cấu hình CI khai báo `java-version: '17'` (hoặc kế thừa cấu hình cũ dùng Java 17), runner thiết lập biến môi trường `JAVA_HOME` và `PATH` trỏ về **Java 17**, gây ra sự không đồng nhất giữa môi trường phát triển (Java 21) và môi trường CI (Java 17).

---

## 3. Đề xuất giải pháp khắc phục

### 3.1. Vị trí cần rà soát và điều chỉnh trong file CI
Cần kiểm tra step thiết lập môi trường Java (sử dụng action `actions/setup-java`) trong file `.github/workflows/ci.yml` của `notification-service` và nâng cấp phiên bản Java lên **21** để đồng nhất với môi trường phát triển.

**Cấu hình hiện tại (gây lỗi do dùng Java 17):**
```yaml
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - name: Checkout code
        uses: actions/checkout@v4

      - name: Setup Java
        uses: actions/setup-java@v4
        with:
          java-version: '17'
          distribution: 'temurin'

      - name: Build with Gradle
        run: |
          chmod +x ./gradlew
          ./gradlew build
```

**Cấu hình sau khi điều chỉnh (đồng bộ sang Java 21):**
```yaml
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - name: Checkout code
        uses: actions/checkout@v4

      - name: Setup Java 21
        uses: actions/setup-java@v4
        with:
          java-version: '21'
          distribution: 'temurin'
          cache: 'gradle'

      - name: Build with Gradle
        run: |
          chmod +x ./gradlew
          ./gradlew build
```

**Giải thích lý do khắc phục được lỗi:**
Khi cập nhật `java-version: '21'` trong `actions/setup-java@v4`, runner GitHub Actions sẽ tải và kích hoạt bộ **JDK 21 (Temurin)** làm runtime mặc định. Lúc này JVM trên CI hỗ trợ đầy đủ class file version `65.0`, loại bỏ hoàn toàn lỗi `UnsupportedClassVersionError`.

### 3.2. Nguyên tắc chung để tránh tái diễn lỗi trong tương lai
1. **Đồng bộ phiên bản JDK giữa Local và CI:** Quy định rõ phiên bản Java tiêu chuẩn của từng service (ví dụ: `notification-service` sử dụng Java 21 LTS) và đảm bảo cả máy lập trình viên lẫn file cấu hình CI đều khai báo chính xác cùng một phiên bản.
2. **Khai báo tường minh phiên bản Java trong công cụ build:** Cấu hình trực tiếp phiên bản Java trong tệp `build.gradle` / `build.gradle.kts` (sử dụng tính năng **Gradle Java Toolchains**) hoặc `pom.xml` để công cụ build tự động kiểm tra và yêu cầu đúng phiên bản JDK thay vì phụ thuộc vào môi trường mặc định của hệ điều hành.
   ```groovy
   java {
       toolchain {
           languageVersion = JavaLanguageVersion.of(21)
       }
   }
   ```
3. **Đồng nhất cấu hình qua các job tách biệt:** Nếu pipeline có nhiều job độc lập (ví dụ `test_job` và `build_job`), đảm bảo tất cả các job đều cấu hình cùng một phiên bản `java-version` trong `actions/setup-java`.
4. **Cập nhật tài liệu kỹ thuật dự án:** Ghi rõ yêu cầu phiên bản JDK trong `README.md` hoặc `ARCHITECTURE_DESIGN.md` của repository để mọi thành viên trong đội ngũ thiết lập môi trường thống nhất.
