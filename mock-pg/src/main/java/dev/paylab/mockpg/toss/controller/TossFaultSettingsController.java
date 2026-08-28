package dev.paylab.mockpg.toss.controller;

import dev.paylab.mockpg.toss.domain.FaultSettings;
import dev.paylab.mockpg.toss.dto.FaultSettingsRequest;
import dev.paylab.mockpg.toss.error.TossErrorCode;
import dev.paylab.mockpg.toss.error.TossException;
import dev.paylab.mockpg.toss.service.TossFaultInjector;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TossFaultSettingsController {

    private final TossFaultInjector injector;

    public TossFaultSettingsController(TossFaultInjector injector) {
        this.injector = injector;
    }

    @PostMapping("/mock/toss/fault-settings")
    public FaultSettings configure(@RequestBody FaultSettingsRequest request) {
        if (request.fault() == null) {
            throw new TossException(TossErrorCode.INVALID_REQUEST);
        }
        FaultSettings settings = new FaultSettings(
                request.fault(), request.delayMillis() == null ? 0 : request.delayMillis());
        injector.configure(settings);
        return settings;
    }

    @DeleteMapping("/mock/toss/fault-settings")
    public void reset() {
        injector.reset();
    }
}
