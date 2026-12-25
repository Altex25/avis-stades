ALTER TABLE review
    ADD COLUMN transport_mode VARCHAR(20)
        CONSTRAINT review_transport_mode_check CHECK (transport_mode IN
            ('CAR', 'CARPOOL', 'TRAIN', 'SUPPORTER_COACH', 'PLANE', 'PUBLIC_TRANSPORT', 'WALK_OR_BIKE', 'OTHER')),
    ADD COLUMN departure_city VARCHAR(100);
