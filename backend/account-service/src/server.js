
require('dotenv').config();

const express = require('express');
const cors = require('cors');
const pool = require('./config/db');
const authRoutes = require('./routes/auth.routes');

const app = express();

// Middleware
app.use(cors());
app.use(express.json());

// Health check
app.get('/health', async (req, res) => {
    try {
        await pool.query('SELECT 1');

        res.status(200).json({
            status: 'OK',
            service: 'Account Service',
            database: 'Connected'
        });
    } catch (error) {
        res.status(503).json({
            status: 'ERROR',
            service: 'Account Service',
            database: 'Disconnected'
        });
    }
});

// Authentication routes
app.use('/api/auth', authRoutes);

// Start server
const PORT = process.env.PORT || 3001;

app.listen(PORT, () => {
    console.log(`Account Service running on port ${PORT}`);
});
