import React, { useState, useEffect, useRef } from 'react';
import { Html5Qrcode } from 'html5-qrcode';
import { qrService } from '../../services/qrService';
import { Camera, CameraOff, Upload, Search, AlertTriangle, X, QrCode } from 'lucide-react';

const MODAL_SCANNER_ID = 'case-create-qr-reader';

function formatModalCameraError(err) {
  if (typeof window !== 'undefined' && window.isSecureContext === false) {
    return 'Camera access requires HTTPS or localhost. Use QR image upload or manual token/roll lookup below.';
  }
  const name = err?.name || '';
  const msg = String(err?.message || err || '');
  if (name === 'NotAllowedError' || name === 'PermissionDeniedError' || /permission/i.test(msg)) {
    return 'Camera permission denied. Allow camera access or use QR image upload / manual lookup below.';
  }
  if (name === 'NotFoundError' || name === 'DevicesNotFoundError' || /no.*camera|not found/i.test(msg)) {
    return 'No camera detected on this device. Upload a QR image file or enter a token/roll number below.';
  }
  if (name === 'NotReadableError' || name === 'TrackStartError' || /in use|busy/i.test(msg)) {
    return 'Camera is currently in use by another application. Use QR image upload or manual lookup below.';
  }
  return msg || 'Unable to start camera. Use QR image upload or manual lookup below.';
}

export const QrScannerModal = ({ isOpen, onClose, onStudentVerified }) => {
  const [cameras, setCameras] = useState([]);
  const [selectedCameraId, setSelectedCameraId] = useState('');
  const [scanning, setScanning] = useState(false);
  const [cameraError, setCameraError] = useState(null);
  const [verifyError, setVerifyError] = useState(null);
  const [verifying, setVerifying] = useState(false);
  const [manualInput, setManualInput] = useState('');

  const html5QrCodeRef = useRef(null);
  const scanningRef = useRef(false);
  const fileInputRef = useRef(null);

  const stopScanner = async () => {
    const instance = html5QrCodeRef.current;
    if (instance && (scanningRef.current || instance.isScanning)) {
      try {
        await instance.stop();
      } catch {
        // ignore teardown errors
      }
      try {
        instance.clear();
      } catch {
        // ignore clear errors
      }
    }
    scanningRef.current = false;
    setScanning(false);
  };

  useEffect(() => {
    if (!isOpen) {
      stopScanner();
      return;
    }

    let active = true;
    setCameraError(null);
    setVerifyError(null);
    setManualInput('');

    if (typeof window !== 'undefined' && window.isSecureContext === false) {
      setCameraError('Camera access requires HTTPS or localhost. Use QR image upload or manual lookup below.');
    } else if (typeof navigator !== 'undefined' && navigator.mediaDevices && typeof MediaStreamTrack !== 'undefined') {
      Html5Qrcode.getCameras()
        .then((devices) => {
          if (!active) return;
          if (devices && devices.length > 0) {
            setCameras(devices);
            const backCam = devices.find((d) => /back|rear|environment/i.test(d.label || ''));
            setSelectedCameraId(backCam ? backCam.id : devices[0].id);
          } else {
            setCameraError('No video cameras detected. Upload a QR image file or use manual lookup below.');
          }
        })
        .catch((err) => {
          if (!active) return;
          setCameraError(formatModalCameraError(err));
        });
    } else {
      setCameraError('Video camera hardware unavailable in current environment. Use QR image upload or manual lookup below.');
    }

    return () => {
      active = false;
      stopScanner();
    };
  }, [isOpen]);

  const getOrCreateScanner = () => {
    if (!html5QrCodeRef.current) {
      html5QrCodeRef.current = new Html5Qrcode(MODAL_SCANNER_ID);
    }
    return html5QrCodeRef.current;
  };

  const verifyDecodedOrManual = async (rawValue, { fromQrScan = false } = {}) => {
    const clean = rawValue.trim();
    if (!clean) return;
    setVerifying(true);
    setVerifyError(null);

    try {
      const payload = (fromQrScan || clean.startsWith('DIGI-STU-'))
        ? clean
        : { rollNumber: clean };
      const data = await qrService.verifyStudentQr(payload);
      if (data && data.valid) {
        await stopScanner();
        onStudentVerified(data);
      } else {
        setVerifyError(data?.message || 'Student QR verification failed.');
      }
    } catch (err) {
      setVerifyError(err?.response?.data?.message || err?.message || 'Verification failed.');
    } finally {
      setVerifying(false);
    }
  };

  const startScanner = async () => {
    setCameraError(null);
    setVerifyError(null);
    if (typeof window !== 'undefined' && window.isSecureContext === false) {
      setCameraError(formatModalCameraError(new Error('Insecure context')));
      return;
    }

    try {
      const scanner = getOrCreateScanner();
      const cameraConfig = selectedCameraId ? selectedCameraId : { facingMode: 'environment' };
      await scanner.start(
        cameraConfig,
        { fps: 10, qrbox: { width: 220, height: 220 } },
        async (decodedText) => {
          await stopScanner();
          await verifyDecodedOrManual(decodedText, { fromQrScan: true });
        },
        () => {}
      );
      scanningRef.current = true;
      setScanning(true);
    } catch (err) {
      scanningRef.current = false;
      setScanning(false);
      setCameraError(formatModalCameraError(err));
    }
  };

  const handleFileUpload = async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setCameraError(null);
    setVerifyError(null);
    await stopScanner();

    try {
      const scanner = getOrCreateScanner();
      const decodedText = await scanner.scanFile(file, false);
      await verifyDecodedOrManual(decodedText, { fromQrScan: true });
    } catch {
      setVerifyError('Could not decode a valid QR code from the uploaded image.');
    } finally {
      if (fileInputRef.current) {
        fileInputRef.current.value = '';
      }
    }
  };

  const handleManualSubmit = (e) => {
    e.preventDefault();
    if (!manualInput.trim()) return;
    verifyDecodedOrManual(manualInput, { fromQrScan: false });
  };

  const handleClose = async () => {
    await stopScanner();
    onClose();
  };

  if (!isOpen) return null;

  return (
    <div
      className="modal show d-block"
      tabIndex="-1"
      role="dialog"
      aria-modal="true"
      aria-labelledby="qr-scanner-modal-title"
      style={{ backgroundColor: 'rgba(15, 23, 42, 0.65)', zIndex: 1055 }}
    >
      <div className="modal-dialog modal-dialog-centered" role="document">
        <div className="modal-content border-0 shadow-lg rounded-3 overflow-hidden">
          <div className="modal-header bg-white border-bottom py-3 px-4">
            <div className="d-flex align-items-center gap-2">
              <QrCode size={18} className="text-primary" />
              <div>
                <h5 id="qr-scanner-modal-title" className="modal-title fw-bold text-dark mb-0 fs-6">
                  Scan Student Digital ID QR
                </h5>
                <div className="text-muted" style={{ fontSize: '0.75rem' }}>
                  Live camera, QR image upload, or manual token/roll verification
                </div>
              </div>
            </div>
            <button
              type="button"
              className="btn-close"
              aria-label="Close QR scanner"
              onClick={handleClose}
            />
          </div>

          <div className="modal-body p-4">
            {cameras.length > 1 && (
              <div className="mb-2 d-flex justify-content-end">
                <select
                  className="form-select form-select-sm"
                  style={{ width: 'auto' }}
                  value={selectedCameraId}
                  onChange={(e) => setSelectedCameraId(e.target.value)}
                  disabled={scanning}
                >
                  {cameras.map((c) => (
                    <option key={c.id} value={c.id}>
                      {c.label || `Camera ${c.id}`}
                    </option>
                  ))}
                </select>
              </div>
            )}

            <div
              className="bg-dark rounded overflow-hidden mx-auto mb-3 position-relative"
              style={{ width: '100%', maxWidth: '380px', minHeight: '240px' }}
            >
              <div id={MODAL_SCANNER_ID} style={{ width: '100%', minHeight: '240px' }} />
              {!scanning && (
                <div
                  className="position-absolute top-0 start-0 w-100 h-100 d-flex flex-column align-items-center justify-content-center text-white-50 p-3 text-center"
                  style={{ pointerEvents: 'none' }}
                >
                  <Camera size={40} className="mb-2 opacity-50" />
                  <div className="small">Camera preview inactive.</div>
                  <div style={{ fontSize: '0.75rem' }} className="text-muted mt-1">
                    Click &ldquo;Start Camera Scanner&rdquo; or upload a QR image below.
                  </div>
                </div>
              )}
            </div>

            {cameraError && (
              <div className="alert alert-warning small py-2 d-flex align-items-start gap-2 mb-3">
                <AlertTriangle size={15} className="flex-shrink-0 mt-0.5" />
                <div>{cameraError}</div>
              </div>
            )}

            {verifyError && (
              <div className="alert alert-danger small py-2 d-flex align-items-start gap-2 mb-3">
                <AlertTriangle size={15} className="flex-shrink-0 mt-0.5" />
                <div>{verifyError}</div>
              </div>
            )}

            <div className="d-flex flex-wrap justify-content-center gap-2 mb-3">
              {!scanning ? (
                <button
                  type="button"
                  className="btn btn-primary btn-sm d-flex align-items-center gap-1.5"
                  onClick={startScanner}
                  disabled={verifying}
                >
                  <Camera size={15} /> Start Camera Scanner
                </button>
              ) : (
                <button
                  type="button"
                  className="btn btn-danger btn-sm d-flex align-items-center gap-1.5"
                  onClick={stopScanner}
                >
                  <CameraOff size={15} /> Stop Camera
                </button>
              )}

              <input
                ref={fileInputRef}
                type="file"
                accept="image/*"
                className="d-none"
                aria-label="Upload Student QR Image"
                onChange={handleFileUpload}
              />
              <button
                type="button"
                className="btn btn-outline-secondary btn-sm d-flex align-items-center gap-1.5"
                onClick={() => fileInputRef.current?.click()}
                disabled={verifying}
              >
                <Upload size={15} /> Scan QR Image File
              </button>
            </div>

            <hr className="my-3 text-muted" />

            <form onSubmit={handleManualSubmit}>
              <label className="form-label small fw-semibold text-muted mb-1">
                Manual QR Token or Student Roll Number Fallback:
              </label>
              <div className="input-group input-group-sm">
                <span className="input-group-text bg-light">
                  <Search size={14} className="text-muted" />
                </span>
                <input
                  type="text"
                  className="form-control"
                  placeholder="e.g. DIGI-STU-... or Roll Number"
                  value={manualInput}
                  onChange={(e) => setManualInput(e.target.value)}
                />
                <button
                  type="submit"
                  className="btn btn-outline-primary"
                  disabled={verifying || !manualInput.trim()}
                >
                  {verifying ? 'Verifying...' : 'Verify'}
                </button>
              </div>
            </form>
          </div>

          <div className="modal-footer bg-light border-top py-2 px-4">
            <button type="button" className="btn btn-secondary btn-sm d-flex align-items-center gap-1" onClick={handleClose}>
              <X size={14} /> Cancel
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};

export default QrScannerModal;
