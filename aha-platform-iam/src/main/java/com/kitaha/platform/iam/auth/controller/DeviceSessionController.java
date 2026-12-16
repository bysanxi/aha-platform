package com.kitaha.platform.iam.auth.controller;

import com.kitaha.platform.iam.auth.session.SessionLifecycle;
import com.kitaha.platform.iam.contract.session.DeviceSessionView;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/token/sessions")
@RequiredArgsConstructor
public class DeviceSessionController {
    public record Revoke(String sessionRef) {}

    private final SessionLifecycle sessions;

    @GetMapping
    public List<DeviceSessionView> list() {
        return sessions.list();
    }

    @PostMapping("/revoke")
    public void revoke(@RequestBody Revoke request) {
        sessions.revoke(request.sessionRef());
    }
}
