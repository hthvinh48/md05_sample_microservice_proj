-- ============================================================================
-- E-Learning Microservices - PostgreSQL Initialization Script
-- Creates 3 isolated databases (Database-per-Service), tables, indexes, and sample data
-- ============================================================================

-- 1. Create Databases
CREATE DATABASE identity_db;
CREATE DATABASE course_db;
CREATE DATABASE order_enrollment_db;

-- ============================================================================
-- DATABASE 1: identity_db (identity-service)
-- ============================================================================
\c identity_db;

CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

CREATE TABLE roles (
    id SERIAL PRIMARY KEY,
    name VARCHAR(50) NOT NULL UNIQUE
);

CREATE TABLE users (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(150) NOT NULL,
    avatar_url VARCHAR(500),
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE user_roles (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role_id INT NOT NULL REFERENCES roles(id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, role_id)
);

CREATE TABLE refresh_tokens (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token VARCHAR(500) NOT NULL UNIQUE,
    expires_at TIMESTAMP NOT NULL,
    revoked BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX idx_users_email ON users(email);
CREATE INDEX idx_refresh_tokens_token ON refresh_tokens(token);

-- Sample Data for identity_db (Password for all test users: "Password@123")
-- BCrypt hash of "Password@123": $2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy
INSERT INTO roles (id, name) VALUES
    (1, 'STUDENT'),
    (2, 'INSTRUCTOR'),
    (3, 'ADMIN');

INSERT INTO users (id, email, password_hash, full_name, status) VALUES
    ('11111111-1111-1111-1111-111111111111', 'admin@elearning.vn', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'System Admin', 'ACTIVE'),
    ('22222222-2222-2222-2222-222222222222', 'instructor@elearning.vn', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'Nguyen Van Giang', 'ACTIVE'),
    ('33333333-3333-3333-3333-333333333333', 'student1@elearning.vn', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'Tran Minh Hoc', 'ACTIVE'),
    ('44444444-4444-4444-4444-444444444444', 'student2@elearning.vn', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'Le Thi Thu', 'ACTIVE');

INSERT INTO user_roles (user_id, role_id) VALUES
    ('11111111-1111-1111-1111-111111111111', 3),
    ('22222222-2222-2222-2222-222222222222', 2),
    ('33333333-3333-3333-3333-333333333333', 1),
    ('44444444-4444-4444-4444-444444444444', 1);

-- ============================================================================
-- DATABASE 2: course_db (course-service)
-- ============================================================================
\c course_db;

CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

CREATE TABLE categories (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    name VARCHAR(150) NOT NULL,
    slug VARCHAR(150) NOT NULL UNIQUE
);

CREATE TABLE courses (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    instructor_id UUID NOT NULL,
    category_id UUID NOT NULL REFERENCES categories(id),
    title VARCHAR(255) NOT NULL,
    slug VARCHAR(255) NOT NULL UNIQUE,
    description TEXT,
    price NUMERIC(12, 2) NOT NULL DEFAULT 0,
    is_limited_slot BOOLEAN NOT NULL DEFAULT FALSE,
    max_students INT NOT NULL DEFAULT 0,
    enrolled_count INT NOT NULL DEFAULT 0,
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE sections (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    course_id UUID NOT NULL REFERENCES courses(id) ON DELETE CASCADE,
    title VARCHAR(255) NOT NULL,
    sort_order INT NOT NULL DEFAULT 1
);

CREATE TABLE lessons (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    section_id UUID NOT NULL REFERENCES sections(id) ON DELETE CASCADE,
    title VARCHAR(255) NOT NULL,
    video_url VARCHAR(500),
    duration_seconds INT NOT NULL DEFAULT 0,
    is_preview BOOLEAN NOT NULL DEFAULT FALSE,
    sort_order INT NOT NULL DEFAULT 1
);

CREATE INDEX idx_courses_status ON courses(status);
CREATE INDEX idx_courses_category ON courses(category_id);

-- Sample Data for course_db
INSERT INTO categories (id, name, slug) VALUES
    ('aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa', 'Backend Java & Microservices', 'backend-java-microservices'),
    ('bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb', 'DevOps & Cloud Native', 'devops-cloud-native');

INSERT INTO courses (id, instructor_id, category_id, title, slug, description, price, is_limited_slot, max_students, enrolled_count, status) VALUES
    ('c1111111-1111-1111-1111-111111111111', '22222222-2222-2222-2222-222222222222', 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa',
     'Java Spring Boot Microservices Thuc Chien', 'java-spring-boot-microservices',
     'Xay dung he thong Microservices voi Spring Boot, Eureka, Gateway, Kafka va Redis.', 1490000.00, FALSE, 0, 120, 'PUBLISHED'),
    ('c2222222-2222-2222-2222-222222222222', '22222222-2222-2222-2222-222222222222', 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb',
     'Bootcamp Kubernetes & Kafka High Concurrency (Live Cohort)', 'bootcamp-k8s-kafka-live',
     'Khoa hoc Live gioi han 20 hoc vien, thuc hanh xu ly giu cho va chiu tai cao.', 2990000.00, TRUE, 20, 1, 'PUBLISHED');

INSERT INTO sections (id, course_id, title, sort_order) VALUES
    ('d1111111-1111-1111-1111-111111111111', 'c1111111-1111-1111-1111-111111111111', 'Phan 1: Kien truc Microservices & Service Discovery', 1),
    ('d2222222-2222-2222-2222-222222222222', 'c2222222-2222-2222-2222-222222222222', 'Phan 1: Redis Distributed Lock & Kafka Event-Driven', 1);

INSERT INTO lessons (id, section_id, title, video_url, duration_seconds, is_preview, sort_order) VALUES
    ('e1111111-1111-1111-1111-111111111111', 'd1111111-1111-1111-1111-111111111111', 'Bai 1: Tong quan kien truc Microservices', 'https://cdn.elearning.vn/hls/course1/lesson1.m3u8', 900, TRUE, 1),
    ('e2222222-2222-2222-2222-222222222222', 'd1111111-1111-1111-1111-111111111111', 'Bai 2: Cau hinh Eureka Server & API Gateway', 'https://cdn.elearning.vn/hls/course1/lesson2.m3u8', 1200, FALSE, 2),
    ('e3333333-3333-3333-3333-333333333333', 'd2222222-2222-2222-2222-222222222222', 'Bai 1: Xu ly Race Condition voi Redis Lock', 'https://cdn.elearning.vn/hls/course2/lesson1.m3u8', 1500, TRUE, 1);

-- ============================================================================
-- DATABASE 3: order_enrollment_db (order-enrollment-service)
-- ============================================================================
\c order_enrollment_db;

CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

CREATE TABLE orders (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id UUID NOT NULL,
    order_code VARCHAR(50) NOT NULL UNIQUE,
    total_amount NUMERIC(12, 2) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    hold_expires_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE order_items (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    order_id UUID NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    course_id UUID NOT NULL,
    price_at_purchase NUMERIC(12, 2) NOT NULL
);

CREATE TABLE payments (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    order_id UUID NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    provider VARCHAR(30) NOT NULL,
    transaction_ref VARCHAR(150) UNIQUE,
    amount NUMERIC(12, 2) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'INIT',
    paid_at TIMESTAMP
);

CREATE TABLE enrollments (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id UUID NOT NULL,
    course_id UUID NOT NULL,
    order_id UUID REFERENCES orders(id),
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    progress_percent NUMERIC(5, 2) NOT NULL DEFAULT 0.00,
    enrolled_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (user_id, course_id)
);

CREATE TABLE lesson_progress (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    enrollment_id UUID NOT NULL REFERENCES enrollments(id) ON DELETE CASCADE,
    lesson_id UUID NOT NULL,
    is_completed BOOLEAN NOT NULL DEFAULT FALSE,
    last_watched_second INT NOT NULL DEFAULT 0,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (enrollment_id, lesson_id)
);

CREATE TABLE outbox_events (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    aggregate_type VARCHAR(100) NOT NULL,
    aggregate_id UUID NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    payload JSONB NOT NULL,
    published BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_orders_user_id ON orders(user_id);
CREATE INDEX idx_orders_status_expires ON orders(status, hold_expires_at);
CREATE INDEX idx_enrollments_user_id ON enrollments(user_id);

-- Sample Data for order_enrollment_db
INSERT INTO orders (id, user_id, order_code, total_amount, status, hold_expires_at) VALUES
    ('f1111111-1111-1111-1111-111111111111', '33333333-3333-3333-3333-333333333333', 'ORD-20261207-0001', 2990000.00, 'PAID', NULL);

INSERT INTO order_items (id, order_id, course_id, price_at_purchase) VALUES
    ('f2222222-2222-2222-2222-222222222222', 'f1111111-1111-1111-1111-111111111111', 'c2222222-2222-2222-2222-222222222222', 2990000.00);

INSERT INTO payments (id, order_id, provider, transaction_ref, amount, status, paid_at) VALUES
    ('f3333333-3333-3333-3333-333333333333', 'f1111111-1111-1111-1111-111111111111', 'VNPAY', 'VNPAY-TXN-998877', 2990000.00, 'SUCCESS', CURRENT_TIMESTAMP);

INSERT INTO enrollments (id, user_id, course_id, order_id, status, progress_percent) VALUES
    ('f4444444-4444-4444-4444-444444444444', '33333333-3333-3333-3333-333333333333', 'c2222222-2222-2222-2222-222222222222', 'f1111111-1111-1111-1111-111111111111', 'ACTIVE', 0.00);
