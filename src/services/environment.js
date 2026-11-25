// Central environment & execution mode resolution for CIVNEXA
// Enforces strict separation between real backend execution and explicit test mocks.

/**
 * Checks if code is executing within a unit/integration test runner (e.g. Vitest, Jest).
 * @returns {boolean}
 */
export const isTestEnvironment = () => {
  if (typeof process !== 'undefined' && (process.env?.NODE_ENV === 'test' || process.env?.VITEST)) {
    return true;
  }
  if (typeof window !== 'undefined' && window.__CIVNEXA_TEST_MODE__ === true) {
    return true;
  }
  return false;
};

/**
 * Checks if explicit mock mode has been requested.
 * Returns true ONLY during automated test runs or when explicit demo/mock flag is enabled.
 * Real application runtime evaluates to FALSE by default, enforcing real backend APIs.
 * @returns {boolean}
 */
export const isExplicitMockMode = () => {
  if (isTestEnvironment()) return true;
  if (typeof window !== 'undefined' && window.__CIVNEXA_USE_MOCKS__ === true) {
    return true;
  }
  try {
    if (typeof import.meta !== 'undefined' && import.meta.env?.VITE_USE_MOCKS === 'true') {
      return true;
    }
  } catch {
    // ignore
  }
  return false;
};

export default {
  isTestEnvironment,
  isExplicitMockMode,
};
