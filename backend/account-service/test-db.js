require('dotenv').config();
const pool = require('./src/config/db');

async function testConnection() {
    try {
        const result = await pool.query(
            'SELECT current_database() AS database, NOW() AS time'
        );

        console.log('PostgreSQL connection successful!');
        console.log('Database:', result.rows[0].database);
        console.log('Time:', result.rows[0].time);
    } catch (error) {
        console.error('PostgreSQL connection failed:', error.message);
    } finally {
        await pool.end();
    }
}

testConnection();