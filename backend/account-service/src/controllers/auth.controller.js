const crypto = require('crypto');
const bcrypt = require('bcryptjs');
const jwt = require('jsonwebtoken');
const userModel = require('../models/user.model');
function generateRefreshToken() {
    return crypto.randomBytes(64).toString('hex');
}

function hashRefreshToken(token) {
    return crypto.createHash('sha256').update(token).digest('hex');
}
// REGISTER
async function register(req, res) {
    try {
        const { email, password, fullName } = req.body;

        // Validate email
        if (typeof email !== 'string' || !email.trim()) {
            return res.status(400).json({
                message: 'A valid email is required'
            });
        }

        const normalizedEmail = email.trim().toLowerCase();

        const emailRegex = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

        if (!emailRegex.test(normalizedEmail)) {
            return res.status(400).json({
                message: 'Invalid email format'
            });
        }

        // Validate password
        if (typeof password !== 'string' || password.length < 8) {
            return res.status(400).json({
                message: 'Password must contain at least 8 characters'
            });
        }

        if (Buffer.byteLength(password, 'utf8') > 72) {
            return res.status(400).json({
                message: 'Password must not exceed 72 bytes'
            });
        }

        // Validate full name
        if (
            fullName !== undefined &&
            fullName !== null &&
            (typeof fullName !== 'string' || fullName.trim().length > 100)
        ) {
            return res.status(400).json({
                message: 'Full name must be a string of at most 100 characters'
            });
        }

        // Check existing account
        const existingUser = await userModel.findByEmail(normalizedEmail);

        if (existingUser) {
            return res.status(409).json({
                message: 'Email already exists'
            });
        }

        // Hash password
        const passwordHash = await bcrypt.hash(password, 12);

        // Create account
        const user = await userModel.createUser({
            email: normalizedEmail,
            passwordHash,
            fullName: fullName ? fullName.trim() : null
        });

        return res.status(201).json({
            message: 'Account registered successfully',
            user
        });

    } catch (error) {
        console.error('Register error:', error);

        if (error.code === '23505') {
            return res.status(409).json({
                message: 'Email already exists'
            });
        }

        return res.status(500).json({
            message: 'Internal server error'
        });
    }
}

// LOGIN
async function login(req, res) {
    try {
        const { email, password } = req.body || {};

        if (
            typeof email !== 'string' ||
            typeof password !== 'string' ||
            !email.trim()
        ) {
            return res.status(400).json({
                message: 'Email and password are required'
            });
        }

        const normalizedEmail = email.trim().toLowerCase();

        if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(normalizedEmail)) {
            return res.status(400).json({
                message: 'Invalid email format'
            });
        }

        if (Buffer.byteLength(password, 'utf8') > 72) {
            return res.status(400).json({
                message: 'Password is too long'
            });
        }

        const user = await userModel.findByEmail(normalizedEmail);

        if (!user) {
            return res.status(401).json({
                message: 'Invalid email or password'
            });
        }

        const isMatch = await bcrypt.compare(password, user.password_hash);

        if (!isMatch) {
            return res.status(401).json({
                message: 'Invalid email or password'
            });
        }

        if (user.status !== 'ACTIVE') {
            return res.status(403).json({
                message: 'Account is not active'
            });
        }

        const roles = await userModel.findRolesByUserId(user.id);

        const accessToken = jwt.sign(
            {
                userId: user.id,
                email: user.email,
                roles
            },
            process.env.JWT_SECRET,
            { expiresIn: '1h' }
        );

        const refreshToken = generateRefreshToken();
        const refreshTokenHash = hashRefreshToken(refreshToken);

        const expiresAt = new Date(
            Date.now() + 7 * 24 * 60 * 60 * 1000
        );

        await userModel.createSession({
            userId: user.id,
            refreshTokenHash,
            expiresAt
        });

        return res.status(200).json({
            message: 'Login successful',
            accessToken,
            refreshToken,
            user: {
                id: user.id,
                email: user.email,
                status: user.status,
                roles
            }
        });

    } catch (error) {
        console.error('Login error:', error);

        return res.status(500).json({
            message: 'Internal server error'
        });
    }
}
// GET CURRENT USER PROFILE
async function getProfile(req, res) {
    try {
        const user = await userModel.findById(req.user.userId);

        if (!user) {
            return res.status(404).json({
                message: 'User not found'
            });
        }

        return res.status(200).json({
            message: 'Profile retrieved successfully',
            user
        });

    } catch (error) {
        console.error('Get profile error:', error);

        return res.status(500).json({
            message: 'Internal server error'
        });
    }
}

// UPDATE CURRENT USER PROFILE
async function updateProfile(req, res) {
    try {
        const { fullName, phone, dateOfBirth } = req.body;

        // Validate full name
        if (
            fullName !== undefined &&
            (typeof fullName !== 'string' ||
             fullName.trim().length === 0 ||
             fullName.trim().length > 100)
        ) {
            return res.status(400).json({
                message: 'Full name must contain 1 to 100 characters'
            });
        }

        // Validate phone
        if (
            phone !== undefined &&
            phone !== null &&
            (typeof phone !== 'string' ||
             !/^[0-9+\-\s()]{8,20}$/.test(phone.trim()))
        ) {
            return res.status(400).json({
                message: 'Invalid phone number'
            });
        }

        // Validate date of birth
        if (dateOfBirth !== undefined && dateOfBirth !== null) {
            if (
                typeof dateOfBirth !== 'string' ||
                !/^\d{4}-\d{2}-\d{2}$/.test(dateOfBirth)
            ) {
                return res.status(400).json({
                    message: 'Date of birth must use YYYY-MM-DD format'
                });
            }

            const parsedDate = new Date(`${dateOfBirth}T00:00:00Z`);

            if (
                Number.isNaN(parsedDate.getTime()) ||
                parsedDate.toISOString().slice(0, 10) !== dateOfBirth ||
                parsedDate > new Date()
            ) {
                return res.status(400).json({
                    message: 'Invalid date of birth'
                });
            }
        }

        if (
            fullName === undefined &&
            phone === undefined &&
            dateOfBirth === undefined
        ) {
            return res.status(400).json({
                message: 'At least one field must be provided'
            });
        }

        // Get current profile
        const currentUser = await userModel.findById(req.user.userId);

        if (!currentUser) {
            return res.status(404).json({
                message: 'User not found'
            });
        }

        // Update profile while preserving unchanged fields
        const updatedProfile = await userModel.updateProfile({
            userId: req.user.userId,
            fullName: fullName !== undefined
                ? fullName.trim()
                : currentUser.full_name,
            phone: phone !== undefined
                ? (phone === null ? null : phone.trim())
                : currentUser.phone,
            dateOfBirth: dateOfBirth !== undefined
                ? dateOfBirth
                : currentUser.date_of_birth
        });

        return res.status(200).json({
            message: 'Profile updated successfully',
            user: updatedProfile
        });

    } catch (error) {
        console.error('Update profile error:', error);

        return res.status(500).json({
            message: 'Internal server error'
        });
    }
}
async function refreshAccessToken(req, res) {
    try {
        const { refreshToken } = req.body || {};

        if (typeof refreshToken !== 'string' || !refreshToken.trim()) {
            return res.status(400).json({
                message: 'Refresh token is required'
            });
        }

        const refreshTokenHash = hashRefreshToken(refreshToken);

        const session = await userModel.findActiveSessionByHash(
            refreshTokenHash
        );

        if (!session) {
            return res.status(401).json({
                message: 'Invalid or expired refresh token'
            });
        }

        const user = await userModel.findById(session.user_id);

        if (!user || user.status !== 'ACTIVE') {
            await userModel.revokeSessionByHash(refreshTokenHash);

            return res.status(401).json({
                message: 'Invalid or inactive account'
            });
        }

        const roles = await userModel.findRolesByUserId(user.id);

        const accessToken = jwt.sign(
            {
                userId: user.id,
                email: user.email,
                roles
            },
            process.env.JWT_SECRET,
            { expiresIn: '1h' }
        );

        return res.status(200).json({
            message: 'Access token refreshed successfully',
            accessToken
        });

    } catch (error) {
        console.error('Refresh token error:', error);

        return res.status(500).json({
            message: 'Internal server error'
        });
    }
}
async function logout(req, res) {
    try {
        const { refreshToken } = req.body || {};

        if (typeof refreshToken !== 'string' || !refreshToken.trim()) {
            return res.status(400).json({
                message: 'Refresh token is required'
            });
        }

        const refreshTokenHash = hashRefreshToken(refreshToken);

        const revokedSession = await userModel.revokeSessionByHash(
            refreshTokenHash
        );

        if (!revokedSession) {
            return res.status(401).json({
                message: 'Invalid or already revoked refresh token'
            });
        }

        return res.status(200).json({
            message: 'Logout successful'
        });

    } catch (error) {
        console.error('Logout error:', error);

        return res.status(500).json({
            message: 'Internal server error'
        });
    }
}
module.exports = {
    register,
    login,
    getProfile,
    updateProfile,
    refreshAccessToken,
    logout
};