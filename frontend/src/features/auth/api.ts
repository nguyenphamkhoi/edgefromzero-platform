import { useMutation } from '@tanstack/react-query';
import { apiClient } from '../../shared/api/client';
import type { RegisterRequest } from './types';

export const authKeys = {
  all: ['auth'] as const,
  register: () => [...authKeys.all, 'register'] as const,
};

/** `POST /api/v1/auth/register` answers 202 with an empty body, whether or not the address is already registered. */
export function useRegister() {
  return useMutation({
    mutationKey: authKeys.register(),
    mutationFn: async (request: RegisterRequest): Promise<void> => {
      await apiClient.post('/api/v1/auth/register', request);
    },
  });
}
