import React, { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { motion } from 'framer-motion';
import {
  ArrowLeft,
  Mail,
  CheckCircle2,
  AlertCircle,
  Calendar,
  ShieldQuestion,
  Lock,
  Eye,
  EyeOff,
} from 'lucide-react';
import { authService } from '../../services/authService';
import { useToast } from '../../context/ToastContext';
import { pageTransitionVariants } from '../../animations/motionVariants';

export const ForgotPasswordPage = () => {
  const navigate = useNavigate();
  const toast = useToast();

  // Step 1: Lookup email -> Step 2: Verify DOB + Security Answer & set new password -> Step 3: Done
  const [step, setStep] = useState(1);
  const [email, setEmail] = useState('');
  const [securityQuestion, setSecurityQuestion] = useState('');
  const [dateOfBirth, setDateOfBirth] = useState('');
  const [securityAnswer, setSecurityAnswer] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [showNewPassword, setShowNewPassword] = useState(false);

  const [isLoading, setIsLoading] = useState(false);
  const [serverError, setServerError] = useState('');

  const handleLookupEmail = async (e) => {
    e.preventDefault();
    setServerError('');

    if (!email || !email.trim()) {
      setServerError('Please enter your institutional email address.');
      return;
    }
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.trim())) {
      setServerError('Please enter a valid email address (e.g., user@civnexa.edu).');
      return;
    }

    setIsLoading(true);
    try {
      const res = await authService.getRecoveryQuestion(email.trim());
      setEmail(res.email || email.trim());
      setSecurityQuestion(res.securityQuestion);
      setStep(2);
    } catch (err) {
      setServerError(err.message || 'Unable to retrieve recovery question for this email.');
    } finally {
      setIsLoading(false);
    }
  };

  const handleResetSubmit = async (e) => {
    e.preventDefault();
    setServerError('');

    if (!dateOfBirth) {
      setServerError('Please enter your Date of Birth.');
      return;
    }
    if (!securityAnswer.trim()) {
      setServerError('Please provide the answer to your security question.');
      return;
    }
    if (!newPassword || newPassword.length < 8) {
      setServerError('New password must be at least 8 characters long.');
      return;
    }
    if (newPassword !== confirmPassword) {
      setServerError('New password and confirmation password do not match.');
      return;
    }

    setIsLoading(true);
    try {
      await authService.resetPassword({
        email: email.trim(),
        dateOfBirth,
        securityAnswer: securityAnswer.trim(),
        newPassword,
        confirmPassword,
      });
      toast.success('Your password has been reset. You may now sign in.', 'Password Updated');
      setStep(3);
      setTimeout(() => {
        navigate('/login');
      }, 1500);
    } catch (err) {
      setServerError(err.message || 'Failed to reset password. Please check your Date of Birth and security answer.');
    } finally {
      setIsLoading(false);
    }
  };

  return (
    <motion.div
      variants={pageTransitionVariants}
      initial="initial"
      animate="animate"
      exit="exit"
      className="cx-card p-4 p-md-5 shadow-lg"
    >
      <div className="mb-4">
        <Link
          to="/login"
          className="text-decoration-none small d-inline-flex align-items-center gap-1.5 text-muted hover-underline mb-3"
        >
          <ArrowLeft size={14} />
          <span>Back to sign in</span>
        </Link>
        <h1 className="h4 fw-bold text-dark mb-1" style={{ color: 'var(--cx-navy-900)' }}>
          Password Recovery
        </h1>
        <p className="text-muted small mb-0">
          {step === 1 && 'Enter your registered institutional email to verify your recovery question.'}
          {step === 2 && 'Verify your Date of Birth and Security Question answer to set a new password.'}
          {step === 3 && 'Password reset completed.'}
        </p>
      </div>

      {serverError && (
        <div className="alert alert-danger p-2.5 small d-flex align-items-center gap-2 mb-3" role="alert">
          <AlertCircle size={16} className="flex-shrink-0" />
          <span>{serverError}</span>
        </div>
      )}

      {step === 1 && (
        <form onSubmit={handleLookupEmail} noValidate>
          <div className="mb-4">
            <label htmlFor="recovery-email" className="cx-form-label">
              Institutional Email Address <span className="text-danger">*</span>
            </label>
            <div className="position-relative">
              <input
                id="recovery-email"
                type="email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="e.g., student@civnexa.edu"
                className="cx-input ps-5"
                disabled={isLoading}
                autoComplete="email"
                required
              />
              <Mail
                size={16}
                className="position-absolute top-50 start-0 translate-middle-y ms-3 text-muted pointer-events-none"
              />
            </div>
          </div>

          <button
            type="submit"
            disabled={isLoading}
            className="cx-btn cx-btn-primary w-100 py-2.5 d-flex align-items-center justify-content-center gap-2"
          >
            {isLoading ? (
              <>
                <span className="spinner-border spinner-border-sm" role="status" aria-hidden="true" />
                <span>Looking up account...</span>
              </>
            ) : (
              <span>Continue to Security Verification</span>
            )}
          </button>
        </form>
      )}

      {step === 2 && (
        <form onSubmit={handleResetSubmit} noValidate>
          <div className="p-2.5 bg-light rounded border small mb-3">
            <div className="text-muted" style={{ fontSize: '0.72rem' }}>Recovering Account</div>
            <div className="fw-semibold text-dark">{email}</div>
          </div>

          <div className="mb-3">
            <label htmlFor="recovery-dob" className="cx-form-label">
              Date of Birth <span className="text-danger">*</span>
            </label>
            <div className="position-relative">
              <input
                id="recovery-dob"
                type="date"
                value={dateOfBirth}
                onChange={(e) => setDateOfBirth(e.target.value)}
                className="cx-input ps-5"
                disabled={isLoading}
                required
              />
              <Calendar
                size={16}
                className="position-absolute top-50 start-0 translate-middle-y ms-3 text-muted pointer-events-none"
              />
            </div>
          </div>

          <div className="mb-3">
            <div className="p-2.5 bg-light rounded border mb-2">
              <div className="d-flex align-items-center gap-1.5 text-primary small fw-semibold mb-1">
                <ShieldQuestion size={15} />
                <span>Security Question</span>
              </div>
              <div className="small fw-medium text-dark">{securityQuestion}</div>
            </div>
            <label htmlFor="recovery-answer" className="cx-form-label">
              Your Security Answer <span className="text-danger">*</span>
            </label>
            <input
              id="recovery-answer"
              type="text"
              value={securityAnswer}
              onChange={(e) => setSecurityAnswer(e.target.value)}
              placeholder="Enter your security answer"
              className="cx-input"
              disabled={isLoading}
              required
            />
          </div>

          <div className="mb-3">
            <label htmlFor="recovery-new-password" className="cx-form-label">
              New Password <span className="text-danger">*</span>
            </label>
            <div className="position-relative">
              <input
                id="recovery-new-password"
                type={showNewPassword ? 'text' : 'password'}
                value={newPassword}
                onChange={(e) => setNewPassword(e.target.value)}
                placeholder="Min. 8 chars (upper, lower, digit, special)"
                className="cx-input ps-5 pe-5"
                disabled={isLoading}
                required
              />
              <Lock
                size={16}
                className="position-absolute top-50 start-0 translate-middle-y ms-3 text-muted pointer-events-none"
              />
              <button
                type="button"
                onClick={() => setShowNewPassword(!showNewPassword)}
                className="btn position-absolute top-50 end-0 translate-middle-y border-0 text-muted p-2"
                aria-label={showNewPassword ? 'Hide password' : 'Show password'}
              >
                {showNewPassword ? <EyeOff size={16} /> : <Eye size={16} />}
              </button>
            </div>
          </div>

          <div className="mb-4">
            <label htmlFor="recovery-confirm-password" className="cx-form-label">
              Confirm New Password <span className="text-danger">*</span>
            </label>
            <input
              id="recovery-confirm-password"
              type={showNewPassword ? 'text' : 'password'}
              value={confirmPassword}
              onChange={(e) => setConfirmPassword(e.target.value)}
              placeholder="Re-enter new password"
              className="cx-input"
              disabled={isLoading}
              required
            />
          </div>

          <div className="d-flex gap-2">
            <button
              type="button"
              className="cx-btn cx-btn-outline py-2"
              onClick={() => {
                setStep(1);
                setServerError('');
              }}
              disabled={isLoading}
            >
              Back
            </button>
            <button
              type="submit"
              disabled={isLoading}
              className="cx-btn cx-btn-primary flex-grow-1 py-2.5 d-flex align-items-center justify-content-center gap-2"
            >
              {isLoading ? (
                <>
                  <span className="spinner-border spinner-border-sm" role="status" aria-hidden="true" />
                  <span>Resetting Password...</span>
                </>
              ) : (
                <span>Reset Password</span>
              )}
            </button>
          </div>
        </form>
      )}

      {step === 3 && (
        <div className="p-3 bg-light rounded-3 border text-center">
          <CheckCircle2 size={32} className="text-success mx-auto mb-2" />
          <h2 className="h6 fw-bold text-dark mb-1">Password Reset Successful</h2>
          <p className="small text-muted mb-3">
            Your password has been updated. Redirecting to sign in...
          </p>
          <Link to="/login" className="cx-btn cx-btn-primary w-100 py-2">
            Return to Sign In
          </Link>
        </div>
      )}
    </motion.div>
  );
};

export default ForgotPasswordPage;
