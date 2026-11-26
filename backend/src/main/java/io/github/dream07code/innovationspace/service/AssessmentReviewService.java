package io.github.dream07code.innovationspace.service;

import io.github.dream07code.innovationspace.security.IdempotencyService;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.security.SessionService;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import java.util.*;

public interface AssessmentReviewService {
  IdempotencyService.StoredResponse create( long submissionId, Map<String, Object> request, SessionPrincipal actor, String key);
  Map<String, Object> list(long submissionId, SessionPrincipal actor, int page, int size);
}
