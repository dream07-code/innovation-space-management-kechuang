package io.github.dream07code.innovationspace.service;

import io.github.dream07code.innovationspace.security.IdempotencyService;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.security.SessionService;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import java.util.*;

public interface LeaderService {
  Map<String, Object> list(SessionPrincipal actor, int page, int size, String direction);
  Map<String, Object> appoint(long id, Map<String, Object> request, SessionPrincipal actor);
  Map<String, Object> update(long id, Map<String, Object> request, SessionPrincipal actor);
  Map<String, Object> revoke(long id, Map<String, Object> request, SessionPrincipal actor);
}
