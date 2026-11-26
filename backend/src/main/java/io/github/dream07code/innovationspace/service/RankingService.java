package io.github.dream07code.innovationspace.service;

import io.github.dream07code.innovationspace.security.IdempotencyService;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.security.SessionService;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import java.util.*;

public interface RankingService {
  Map<String, Object> overall(int page, int size, String period, String month);
  Map<String, Object> direction(long direction, int page, int size, String period, String month);
  Map<String, Object> me(SessionPrincipal principal, String period, String month);
}
