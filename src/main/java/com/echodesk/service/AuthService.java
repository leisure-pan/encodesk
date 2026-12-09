package com.echodesk.service;

import com.echodesk.auth.CurrentUser;
import com.echodesk.auth.Role;
import com.echodesk.auth.SessionStore;
import com.echodesk.common.ApiException;
import com.echodesk.common.ErrorCode;
import com.echodesk.dto.response.AccountView;
import com.echodesk.dto.response.DemoSummary;
import com.echodesk.dto.response.LoginResult;
import com.echodesk.dto.response.MeView;
import com.echodesk.entity.UserEntity;
import com.echodesk.mapper.UserMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** 认证与会话。演示环境用工号登录，正式环境替换为 SSO 回调，会话结构不变。 */
@Service
public class AuthService {

    private final UserMapper users;
    private final SessionStore sessions;
    private final Duration ttl;

    public AuthService(UserMapper users,
                       SessionStore sessions,
                       @Value("${echodesk.session-ttl-hours:12}") long ttlHours) {
        this.users = users;
        this.sessions = sessions;
        this.ttl = Duration.ofHours(ttlHours);
    }

    public LoginResult login(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new ApiException(ErrorCode.INVALID_PARAM, "user_id 不能为空", Map.of("field", "user_id"));
        }
        UserEntity entity = users.findById(userId.trim());
        if (entity == null) {
            throw new ApiException(ErrorCode.UNAUTHENTICATED, "账号不存在或未导入演示数据");
        }
        Role role = Role.from(entity.getRole());
        CurrentUser currentUser = new CurrentUser(entity.getUserId(), entity.getName(), entity.getDept(), role);
        sessions.purgeExpired();
        String token = sessions.create(currentUser, ttl);
        return new LoginResult(token, Instant.now().plus(ttl), currentUser);
    }

    public MeView me(CurrentUser user) {
        return new MeView(user, user.role().capabilities(), Instant.now());
    }

    public void logout(String token) {
        sessions.invalidate(token);
    }

    public Duration ttl() {
        return ttl;
    }

    /**
     * 登录页提示：只给数量与各角色一个示例工号。
     * 不返回完整名册——名单本身属于内部信息，未登录不应可拉取。
     */
    public DemoSummary demoSummary() {
        List<UserEntity> all = users.findByRoles(List.of(Role.EMPLOYEE.code(), Role.AGENT.code()));
        long employee = countOf(all, Role.EMPLOYEE);
        long agent = countOf(all, Role.AGENT);
        List<AccountView> samples = new ArrayList<>();
        firstOf(all, Role.EMPLOYEE).ifPresent(u -> samples.add(view(u)));
        firstOf(all, Role.AGENT).ifPresent(u -> samples.add(view(u)));
        return new DemoSummary(Map.of("employee", employee, "agent", agent), List.copyOf(samples));
    }

    private AccountView view(UserEntity u) {
        return new AccountView(u.getUserId(), u.getName(), u.getDept(), Role.from(u.getRole()));
    }

    private long countOf(List<UserEntity> users, Role role) {
        return users.stream().filter(u -> role.code().equalsIgnoreCase(u.getRole())).count();
    }

    private Optional<UserEntity> firstOf(List<UserEntity> users, Role role) {
        return users.stream().filter(u -> role.code().equalsIgnoreCase(u.getRole())).findFirst();
    }
}
