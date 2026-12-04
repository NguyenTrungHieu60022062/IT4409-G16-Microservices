const pool = require('../config/db');

// Tìm tài khoản theo email
async function findByEmail(email) {
    const query = `
        SELECT id, email, password_hash, status, created_at
        FROM users
        WHERE email = $1
        LIMIT 1
    `;

    const result = await pool.query(query, [email]);
    return result.rows[0] || null;
}

// Tìm tài khoản theo ID
async function findById(id) {
    const query = `
        SELECT
            u.id,
            u.email,
            u.status,
            u.created_at,
            p.full_name,
            p.phone,
            p.date_of_birth
        FROM users u
        LEFT JOIN user_profiles p ON p.user_id = u.id
        WHERE u.id = $1
        LIMIT 1
    `;

    const result = await pool.query(query, [id]);
    return result.rows[0] || null;
}

// Tạo tài khoản mới và gán role CUSTOMER
async function createUser({ email, passwordHash, fullName }) {
    const client = await pool.connect();

    try {
        await client.query('BEGIN');

        const userQuery = `
            INSERT INTO users (email, password_hash)
            VALUES ($1, $2)
            RETURNING id, email, status, created_at
        `;

        const userResult = await client.query(userQuery, [
            email,
            passwordHash
        ]);

        const user = userResult.rows[0];

        await client.query(
            `INSERT INTO user_profiles (user_id, full_name)
             VALUES ($1, $2)`,
            [user.id, fullName || null]
        );

        await client.query(
            `INSERT INTO user_roles (user_id, role_id)
             SELECT $1, id
             FROM roles
             WHERE name = 'CUSTOMER'`,
            [user.id]
        );

        await client.query('COMMIT');

        return user;
    } catch (error) {
        await client.query('ROLLBACK');
        throw error;
    } finally {
        client.release();
    }
}

// Find roles assigned to a user
async function findRolesByUserId(userId) {
    const query = `
        SELECT r.name
        FROM user_roles ur
        JOIN roles r ON r.id = ur.role_id
        WHERE ur.user_id = $1
    `;

    const result = await pool.query(query, [userId]);

    return result.rows.map(row => row.name);
}

// Update user profile
async function updateProfile({ userId, fullName, phone, dateOfBirth }) {
    const query = `
        UPDATE user_profiles
        SET
            full_name = $2,
            phone = $3,
            date_of_birth = $4
        WHERE user_id = $1
        RETURNING user_id, full_name, phone, date_of_birth
    `;

    const result = await pool.query(query, [
        userId,
        fullName,
        phone,
        dateOfBirth
    ]);

    return result.rows[0] || null;
}

async function createSession({ userId, refreshTokenHash, expiresAt }) {
    const query = `
        INSERT INTO user_sessions (
            id,
            user_id,
            refresh_token_hash,
            expires_at,
            created_at
        )
        VALUES (
            gen_random_uuid(),
            $1,
            $2,
            $3,
            NOW()
        )
        RETURNING id, user_id, expires_at, created_at
    `;

    const result = await pool.query(query, [
        userId,
        refreshTokenHash,
        expiresAt
    ]);

    return result.rows[0];
}

async function findActiveSessionByHash(refreshTokenHash) {
    const query = `
        SELECT id, user_id, refresh_token_hash, expires_at
        FROM user_sessions
        WHERE refresh_token_hash = $1
          AND revoked_at IS NULL
          AND expires_at > NOW()
    `;

    const result = await pool.query(query, [refreshTokenHash]);

    return result.rows[0] || null;
}

async function revokeSessionByHash(refreshTokenHash) {
    const query = `
        UPDATE user_sessions
        SET revoked_at = NOW()
        WHERE refresh_token_hash = $1
          AND revoked_at IS NULL
        RETURNING id
    `;

    const result = await pool.query(query, [refreshTokenHash]);

    return result.rows[0] || null;
}
module.exports = {
    findByEmail,
    findById,
    createUser,
    findRolesByUserId,
    updateProfile,
    createSession,
    findActiveSessionByHash,
    revokeSessionByHash
};