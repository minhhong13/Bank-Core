package vn.bankcore.auth.repository;

import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Repository;
import vn.bankcore.oracle.OracleOperationGate;
import vn.bankcore.auth.model.AuthUser;
import vn.bankcore.auth.model.TokenState;

@Repository
public class OracleAuthRepository implements AuthRepository {
    private static final String FIND_BY_USERNAME = """
            SELECT nd.nd_id, nd.ten_dang_nhap, nd.mat_khau_hash, vt.ma_vai_tro,
                   nd.trang_thai, nd.khoa_den, nd.phien_ban_token,
                   COALESCE(nv.ho_ten, kh.ho_ten) AS ten_hien_thi,
                   nv.cn_id, cn.ten_chi_nhanh
              FROM DT08_OWNER.nguoi_dung nd
              JOIN DT08_OWNER.vai_tro vt ON vt.vt_id = nd.vt_id
              LEFT JOIN DT08_OWNER.nhan_vien nv ON nv.nv_id = nd.nv_id
              LEFT JOIN DT08_OWNER.chi_nhanh cn ON cn.cn_id = nv.cn_id
              LEFT JOIN DT08_OWNER.khach_hang kh ON kh.kh_id = nd.kh_id
             WHERE UPPER(nd.ten_dang_nhap) = UPPER(?)
            """;
    private static final String FIND_TOKEN_STATE = """
            SELECT nd.phien_ban_token, nd.trang_thai, vt.ma_vai_tro
              FROM DT08_OWNER.nguoi_dung nd
              JOIN DT08_OWNER.vai_tro vt ON vt.vt_id = nd.vt_id
             WHERE nd.nd_id = ?
            """;
    private static final String FIND_BY_ID = FIND_BY_USERNAME.replace(
            "WHERE UPPER(nd.ten_dang_nhap) = UPPER(?)", "WHERE nd.nd_id = ?");
    private static final String RECORD_LOGIN =
            "{ call DT08_OWNER.PKG_AUTH.ghi_nhan_dang_nhap(?, ?, ?, ?, ?) }";

    private final ObjectProvider<DataSource> dataSources;
    private final OracleOperationGate operationGate;

    public OracleAuthRepository(ObjectProvider<DataSource> dataSources, OracleOperationGate operationGate) {
        this.dataSources = dataSources;
        this.operationGate = operationGate;
    }

    @Override
    public Optional<AuthUser> findByUsername(String username) {
        // Authentication hash reads are not part of the DT08_READ grant set until TV1 approves them.
        operationGate.requirePackageExecution();
        try {
            List<AuthUser> rows = jdbc().query(FIND_BY_USERNAME, (rs, rowNum) -> mapUser(rs), username);
            if (rows.size() > 1) throw new AuthUnavailableException();
            return rows.stream().findFirst();
        } catch (DataAccessException failure) {
            throw new AuthUnavailableException(failure);
        }
    }

    @Override
    public Optional<TokenState> findTokenState(Connection connection, long ndId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(FIND_TOKEN_STATE)) {
            statement.setLong(1, ndId);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                TokenState state = new TokenState(rs.getLong("phien_ban_token"), rs.getString("trang_thai"), rs.getString("ma_vai_tro"));
                if (rs.next()) throw new SQLException("Duplicate token-state rows.");
                return Optional.of(state);
            }
        }
    }

    @Override
    public Optional<AuthUser> findById(Connection connection, long ndId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(FIND_BY_ID)) {
            statement.setLong(1, ndId);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                AuthUser user = mapUser(rs);
                if (rs.next()) throw new SQLException("Duplicate user rows.");
                return Optional.of(user);
            }
        }
    }

    @Override
    public boolean recordLogin(String username, String outcome, String ipAddress, String device) {
        operationGate.requireAuthenticationAuditAccess();
        if (!List.of("THANH_CONG", "SAI_MAT_KHAU", "BI_KHOA").contains(outcome)) {
            throw new IllegalArgumentException("Unsupported login result.");
        }
        try {
            Integer locked = jdbc().execute((ConnectionCallback<Integer>) connection -> {
                try (CallableStatement call = connection.prepareCall(RECORD_LOGIN)) {
                    call.setString(1, username);
                    call.setString(2, outcome);
                    call.setString(3, ipAddress);
                    call.setString(4, device);
                    call.registerOutParameter(5, java.sql.Types.NUMERIC);
                    call.execute();
                    return call.getInt(5);
                }
            });
            return locked != null && locked == 1;
        } catch (RuntimeException failure) {
            // In particular, do not bypass DB lockout/history if this principal lacks package EXECUTE.
            throw new AuthUnavailableException(failure);
        }
    }

    private JdbcTemplate jdbc() {
        DataSource source = dataSources.getIfAvailable();
        if (source == null) throw new AuthUnavailableException();
        return new JdbcTemplate(source);
    }

    private static AuthUser mapUser(ResultSet rs) throws SQLException {
        Timestamp lockedTimestamp = rs.getTimestamp("khoa_den");
        long branchValue = rs.getLong("cn_id");
        Long branchId = rs.wasNull() ? null : branchValue;
        return new AuthUser(
                rs.getLong("nd_id"), rs.getString("ten_dang_nhap"), rs.getString("mat_khau_hash"),
                rs.getString("ma_vai_tro"), rs.getString("trang_thai"),
                lockedTimestamp == null ? null : lockedTimestamp.toLocalDateTime(),
                rs.getLong("phien_ban_token"), rs.getString("ten_hien_thi"), branchId,
                rs.getString("ten_chi_nhanh"));
    }
}
