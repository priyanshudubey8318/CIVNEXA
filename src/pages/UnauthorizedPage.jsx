import React from 'react';
import { Link } from 'react-router-dom';
import AnimatedPage from '../components/common/AnimatedPage';
import { ShieldAlert, Home } from 'lucide-react';
import { useAuth } from '../context/AuthContext';

export const UnauthorizedPage = () => {
  const { currentRole } = useAuth();

  return (
    <AnimatedPage>
      <div
        className="d-flex flex-column align-items-center justify-content-center text-center p-5 my-5"
        style={{ minHeight: '50vh' }}
      >
        <div
          className="d-flex align-items-center justify-content-center rounded-circle p-4 mb-3"
          style={{ backgroundColor: 'var(--cx-danger-bg)', color: 'var(--cx-danger)', width: '80px', height: '80px' }}
        >
          <ShieldAlert size={40} />
        </div>
        <h1 className="h3 fw-bold text-dark mb-2">Access Restricted</h1>
        <p className="text-muted small mb-4" style={{ maxWidth: '420px' }}>
          You do not have permission to view this page ({currentRole.label}).
        </p>
        <Link to="/dashboard" className="cx-btn cx-btn-primary text-decoration-none">
          <Home size={15} />
          <span>Return to Dashboard</span>
        </Link>
      </div>
    </AnimatedPage>
  );
};

export default UnauthorizedPage;
