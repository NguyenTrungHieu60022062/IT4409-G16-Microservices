const express = require('express');
const authController = require('../controllers/auth.controller');
const authenticateToken = require('../middleware/auth.middleware');

const router = express.Router();
const authorizeRoles = require('../middleware/role.middleware');
// Public routes
router.post('/register', authController.register);
router.post('/login', authController.login);
router.post('/refresh', authController.refreshAccessToken);
router.post('/logout', authController.logout);
// Protected routes
router.get('/me', authenticateToken, authController.getProfile);
// Temporary authorization test routes
router.put('/me', authenticateToken, authController.updateProfile);
module.exports = router;