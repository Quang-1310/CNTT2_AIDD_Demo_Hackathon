package com.pawcare.controller;

import com.pawcare.dto.CompleteStayRequest;
import com.pawcare.dto.CreateStayRequest;
import com.pawcare.dto.RescheduleLogResponse;
import com.pawcare.dto.RescheduleRequest;
import com.pawcare.dto.RescheduleResponse;
import com.pawcare.dto.StayResponse;
import com.pawcare.service.StayService;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/stays")
public class StayController {

  private final StayService stayService;

  public StayController(StayService stayService) {
    this.stayService = stayService;
  }

  @GetMapping
  public ResponseEntity<List<StayResponse>> listStays(
      @RequestParam(required = false) String petName,
      @RequestParam(required = false) String status) {
    return ResponseEntity.ok(stayService.listStays(petName, status));
  }

  @PostMapping
  public ResponseEntity<StayResponse> createStay(@RequestBody CreateStayRequest request) {
    return ResponseEntity.status(HttpStatus.CREATED).body(stayService.createStay(request));
  }

  @PostMapping("/{id}/cancel")
  public ResponseEntity<StayResponse> cancelStay(@PathVariable Long id) {
    return ResponseEntity.ok(stayService.cancelStay(id));
  }

  @PostMapping("/{id}/reschedule")
  public ResponseEntity<RescheduleResponse> rescheduleStay(
      @PathVariable Long id, @RequestBody RescheduleRequest request) {
    return ResponseEntity.ok(stayService.rescheduleStay(id, request));
  }

  @GetMapping("/{id}/reschedules")
  public ResponseEntity<List<RescheduleLogResponse>> getRescheduleHistory(@PathVariable Long id) {
    return ResponseEntity.ok(stayService.getRescheduleHistory(id));
  }

  @PostMapping("/{id}/complete")
  public ResponseEntity<StayResponse> completeStay(
      @PathVariable Long id, @RequestBody(required = false) CompleteStayRequest request) {
    return ResponseEntity.ok(stayService.completeStay(id, request));
  }
}

