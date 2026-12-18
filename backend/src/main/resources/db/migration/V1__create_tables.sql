-- 상태 값은 값을 추가하기 쉽도록 MySQL ENUM 대신 VARCHAR로 둔다.

CREATE TABLE room_type (
    id   BIGINT       NOT NULL AUTO_INCREMENT,
    name VARCHAR(50)  NOT NULL,
    PRIMARY KEY (id)
);

CREATE TABLE room (
    id                  BIGINT      NOT NULL AUTO_INCREMENT,
    room_type_id        BIGINT      NOT NULL,
    number              VARCHAR(10) NOT NULL,
    housekeeping_status VARCHAR(20) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_room_number UNIQUE (number),
    CONSTRAINT fk_room_room_type FOREIGN KEY (room_type_id) REFERENCES room_type (id)
);

CREATE TABLE reservation (
    id                 BIGINT       NOT NULL AUTO_INCREMENT,
    room_type_id       BIGINT       NOT NULL,
    guest_name         VARCHAR(100) NOT NULL,
    check_in           DATE         NOT NULL,
    check_out          DATE         NOT NULL,
    status             VARCHAR(20)  NOT NULL,
    requested_room_id  BIGINT       NULL,
    assignment_version BIGINT       NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT fk_reservation_room_type FOREIGN KEY (room_type_id) REFERENCES room_type (id),
    CONSTRAINT fk_reservation_requested_room FOREIGN KEY (requested_room_id) REFERENCES room (id),
    CONSTRAINT ck_reservation_dates CHECK (check_in < check_out)
);

CREATE TABLE room_block (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    room_id    BIGINT       NOT NULL,
    start_date DATE         NOT NULL,
    end_date   DATE         NOT NULL,
    reason     VARCHAR(200) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_room_block_room FOREIGN KEY (room_id) REFERENCES room (id),
    CONSTRAINT ck_room_block_dates CHECK (start_date < end_date)
);

-- uk_occupancy_room_date가 이중 배정을 막는다.
CREATE TABLE occupancy (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    room_id        BIGINT      NOT NULL,
    stay_date      DATE        NOT NULL,
    type           VARCHAR(20) NOT NULL,
    reservation_id BIGINT      NULL,
    room_block_id  BIGINT      NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_occupancy_room_date UNIQUE (room_id, stay_date),
    CONSTRAINT fk_occupancy_room FOREIGN KEY (room_id) REFERENCES room (id),
    CONSTRAINT fk_occupancy_reservation FOREIGN KEY (reservation_id) REFERENCES reservation (id),
    CONSTRAINT fk_occupancy_room_block FOREIGN KEY (room_block_id) REFERENCES room_block (id),
    INDEX idx_occupancy_reservation (reservation_id),
    INDEX idx_occupancy_date_room (stay_date, room_id)
);
