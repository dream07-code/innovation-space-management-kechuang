package io.github.dream07code.testsupport;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.jdbc.datasource.DelegatingDataSource;

/**
 * 测试专用：数一数一次请求到底发了多少条 SQL。
 *
 * <p>包在 DataSource 外面，JdbcTemplate 和 MyBatis 的语句都会被计入；
 * 预编译语句按 {@code prepareStatement} 计数，与业务语义无关，只用来对比重构前后。
 */
public class SqlCounter extends DelegatingDataSource {

    private final AtomicLong statements = new AtomicLong();

    public SqlCounter(javax.sql.DataSource delegate) {
        super(delegate);
    }

    public long count() {
        return statements.get();
    }

    public void reset() {
        statements.set(0);
    }

    @Override
    public Connection getConnection() throws java.sql.SQLException {
        return wrap(super.getConnection());
    }

    @Override
    public Connection getConnection(String username, String password) throws java.sql.SQLException {
        return wrap(super.getConnection(username, password));
    }

    private Connection wrap(Connection real) {
        InvocationHandler handler =
                (Object proxy, Method method, Object[] args) -> {
                    String name = method.getName();
                    if ("prepareStatement".equals(name)
                            || "prepareCall".equals(name)
                            || "createStatement".equals(name)) {
                        statements.incrementAndGet();
                    }
                    try {
                        return method.invoke(real, args);
                    } catch (java.lang.reflect.InvocationTargetException e) {
                        throw e.getCause();
                    }
                };
        return (Connection)
                Proxy.newProxyInstance(Connection.class.getClassLoader(), new Class<?>[] {Connection.class}, handler);
    }
}
