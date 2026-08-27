package dev.paylab.mockpg.toss.error;

public class TossException extends RuntimeException {

    public final TossErrorCode code;

    public TossException(TossErrorCode code) {
        super(code.message);
        this.code = code;
    }
}
