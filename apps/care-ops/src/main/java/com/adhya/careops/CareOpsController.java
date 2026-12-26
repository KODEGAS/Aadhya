package com.adhya.careops;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1")
class CareOpsController {
    private final CareOpsActorContext actors;
    private final OperationsService operations;
    private final ObjectMapper json;

    CareOpsController(CareOpsActorContext actors, OperationsService operations, ObjectMapper json) {
        this.actors = actors;
        this.operations = operations;
        this.json = json;
    }

    @GetMapping({"/alerts", "/notifications"})
    List<Map<String, Object>> alerts(@RequestParam(defaultValue = "100") int limit,
                                    @RequestParam(defaultValue = "0") int offset,
                                    HttpServletRequest request) {
        return operations.alerts(actors.identity(request), limit, offset);
    }

    @GetMapping(value = "/notifications/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter notifications(HttpServletRequest request) throws java.io.IOException {
        var scope = actors.identity(request);
        SseEmitter emitter = new SseEmitter(8_000L);
        emitter.send(SseEmitter.event().name("alerts").reconnectTime(8_000)
            .data(json.writeValueAsString(operations.alerts(scope, 100, 0))));
        emitter.complete();
        return emitter;
    }

    @PostMapping("/alerts/{id}/acknowledge")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void acknowledge(@PathVariable String id, HttpServletRequest request) {
        operations.acknowledge(id, actors.identity(request));
    }
}
