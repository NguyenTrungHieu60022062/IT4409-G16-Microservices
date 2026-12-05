
function authorizeRoles(...allowedRoles) {
    return (req, res, next) => {
        if (!req.user) {
            return res.status(401).json({
                message: 'Authentication required'
            });
        }

        const userRoles = req.user.roles || [];

        const hasPermission = allowedRoles.some(role =>
            userRoles.includes(role)
        );

        if (!hasPermission) {
            return res.status(403).json({
                message: 'Access denied'
            });
        }

        next();
    };
}

module.exports = authorizeRoles;
