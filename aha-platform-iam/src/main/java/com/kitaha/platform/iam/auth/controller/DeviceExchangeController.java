package com.kitaha.platform.iam.auth.controller;

import cn.dev33.satoken.same.SaSameUtil;
import com.kitaha.platform.iam.auth.session.SessionProtocol;
import com.kitaha.platform.iam.contract.session.DeviceSessionApi;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping(DeviceSessionApi.PATH)
public class DeviceExchangeController implements DeviceSessionApi {
    private final SessionProtocol protocol;
    private final HttpServletResponse response;

    private void internal() {
        response.setHeader("Cache-Control", "no-store");
        SaSameUtil.checkCurrentRequestToken();
    }

    @Override
    public Challenge challenge() {
        internal();
        return protocol.challenge();
    }

    @Override
    public Reply prepare(Request request) {
        internal();
        return protocol.prepare(request);
    }

    @Override
    public Reply commit(Request request) {
        internal();
        return protocol.commit(request);
    }

    @Override
    public Reply status(Request request) {
        internal();
        return protocol.status(request);
    }

    @Override
    public Reply cancel(Request request) {
        internal();
        return protocol.cancel(request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Void> malformed() {
        return ResponseEntity.badRequest().header("Cache-Control", "no-store").build();
    }
}
