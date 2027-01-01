/**
 * The two users that DevDataSeeder creates in the backend.
 * Temporary: in Stage 3 the user comes from the Keycloak token.
 */
export const DEV_USERS = [
  { id: '11111111-1111-1111-1111-111111111111', name: 'User 1' },
  { id: '22222222-2222-2222-2222-222222222222', name: 'User 2' },
] as const;
