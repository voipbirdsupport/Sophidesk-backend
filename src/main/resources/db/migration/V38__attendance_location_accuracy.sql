ALTER TABLE attendance_shifts
    DROP CONSTRAINT attendance_shifts_office_location_check,
    ADD CONSTRAINT attendance_shifts_office_location_check
        CHECK (office_location IN ('IN_OFFICE','OUT_OF_OFFICE','UNCERTAIN','UNKNOWN'));
