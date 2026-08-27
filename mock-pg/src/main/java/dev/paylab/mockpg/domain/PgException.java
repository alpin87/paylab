package dev.paylab.mockpg.domain;

public class PgException extends RuntimeException {

    public final PgErrorCode code;

    public PgException(PgErrorCode code) {
        super(code.message);
        this.code = code;
    }
}
