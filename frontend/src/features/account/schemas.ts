import { z } from 'zod';
import { registerSchema } from '../auth/schemas';

/** Limits mirror the backend (IDN-07 §2): the current password is only checked for presence, the new one is 10 to 128. */
export const changePasswordSchema = z
  .object({
    currentPassword: z.string().min(1, 'Enter your current password.').max(1024, 'Use at most 1024 characters.'),
    newPassword: registerSchema.shape.password,
    confirm: z.string().min(1, 'Type the new password again.'),
  })
  .refine((values) => values.newPassword === values.confirm, {
    path: ['confirm'],
    message: 'The two passwords do not match.',
  });

export type ChangePasswordFormValues = z.input<typeof changePasswordSchema>;
export type ChangePasswordFormData = z.output<typeof changePasswordSchema>;

export const changeEmailSchema = z.object({
  newEmail: registerSchema.shape.email,
  currentPassword: z.string().min(1, 'Enter your current password.').max(1024, 'Use at most 1024 characters.'),
});

export type ChangeEmailFormValues = z.input<typeof changeEmailSchema>;
export type ChangeEmailFormData = z.output<typeof changeEmailSchema>;
