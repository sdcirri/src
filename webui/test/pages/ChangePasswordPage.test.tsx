import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { ApiError } from '@/api/types.ts';

const { navigate, updatePassword, useSession } = vi.hoisted(() => ({
    navigate: vi.fn(),
    updatePassword: vi.fn(),
    useSession: vi.fn(),
}));

vi.mock('react-router', () => ({
    useNavigate: () => navigate,
    Navigate: ({ to }: { to: string }) => <div>Redirect to {to}</div>,
}));
vi.mock('@/session/useSession.ts', () => ({ useSession }));
vi.mock('@alerix/m3-loading-indicator/react', () => ({
    M3LoadingIndicator: () => <div role='status'>Loading</div>,
}));

import ChangePasswordPage from '@/pages/ChangePasswordPage.tsx';

const OLD_PASSWORD = 'OldPassw0rd!';
const NEW_PASSWORD = 'NewPassw0rd!';
// What WebCrypto throws when AES-GCM decryption fails
const OPERATION_ERROR = Object.assign(new Error('Decryption failed'), { name: 'OperationError' });

function fill(oldPassword = OLD_PASSWORD, newPassword = NEW_PASSWORD, passwordConfirm = newPassword) {
    fireEvent.change(screen.getByLabelText('Old password'), { target: { value: oldPassword } });
    fireEvent.change(screen.getByLabelText('New password'), { target: { value: newPassword } });
    fireEvent.change(screen.getByLabelText('Confirm new password'), { target: { value: passwordConfirm } });
}

function submit() {
    fireEvent.click(screen.getByRole('button', { name: 'Submit' }));
}

describe('ChangePasswordPage', () => {
    beforeEach(() => {
        navigate.mockReset();
        updatePassword.mockReset();
        useSession.mockReturnValue({ session: { status: 'unlocked' }, updatePassword });
        vi.stubGlobal('requestAnimationFrame', (callback: FrameRequestCallback) => {
            callback(0);
            return 0;
        });
    });

    afterEach(() => {
        vi.unstubAllGlobals();
    });

    it('redirects to main when the session is not unlocked', () => {
        useSession.mockReturnValue({ session: { status: 'locked' }, updatePassword });
        render(<ChangePasswordPage />);

        expect(screen.getByText('Redirect to /')).toBeInTheDocument();
        expect(screen.queryByRole('button', { name: 'Submit' })).not.toBeInTheDocument();
    });

    it('changes the password and goes back', async () => {
        updatePassword.mockResolvedValueOnce(undefined);
        render(<ChangePasswordPage />);

        fill();
        submit();

        await waitFor(() => {
            expect(navigate).toHaveBeenCalledWith(-1);
        });
        expect(updatePassword).toHaveBeenCalledExactlyOnceWith(OLD_PASSWORD, NEW_PASSWORD);
    });

    it('goes back without changing the password when Cancel is clicked', () => {
        render(<ChangePasswordPage />);

        fill();     // valid data, so that an accidental submit would go through
        fireEvent.click(screen.getByRole('button', { name: 'Cancel' }));

        expect(navigate).toHaveBeenCalledExactlyOnceWith(-1);
        expect(updatePassword).not.toHaveBeenCalled();
    });

    it.each([
        ['same as the old one', OLD_PASSWORD, OLD_PASSWORD, 'New password is the same as the old password'],
        ['7 characters long', 'Short1!', 'Short1!', 'Password must be between 8 and 255 characters'],
        ['256 characters long', 'a'.repeat(256), 'a'.repeat(256), 'Password must be between 8 and 255 characters'],
        ['different from its confirmation', NEW_PASSWORD, 'Different1!', 'Passwords don\'t match'],
    ])('rejects a new password that is %s', async (_, newPassword, passwordConfirm, message) => {
        render(<ChangePasswordPage />);

        fill(OLD_PASSWORD, newPassword, passwordConfirm);
        submit();

        expect(await screen.findByText(message)).toBeInTheDocument();
        expect(updatePassword).not.toHaveBeenCalled();
        expect(screen.getByRole('button', { name: 'Submit' })).toBeEnabled();
    });

    it.each([8, 255])('accepts a new password of %i characters', async length => {
        updatePassword.mockResolvedValueOnce(undefined);
        render(<ChangePasswordPage />);

        fill(OLD_PASSWORD, 'a'.repeat(length));
        submit();

        await waitFor(() => {
            expect(updatePassword).toHaveBeenCalledWith(OLD_PASSWORD, 'a'.repeat(length));
        });
    });

    it('disables the buttons while the request is pending', async () => {
        let resolve!: () => void;
        updatePassword.mockReturnValueOnce(new Promise<void>(r => { resolve = r; }));
        render(<ChangePasswordPage />);

        fill();
        submit();

        expect(screen.getByRole('button', { name: 'Submit' })).toBeDisabled();
        expect(screen.getByRole('button', { name: 'Cancel' })).toBeDisabled();
        expect(screen.getByRole('status')).toBeInTheDocument();
        expect(navigate).not.toHaveBeenCalled();

        resolve();

        await waitFor(() => {
            expect(screen.getByRole('button', { name: 'Submit' })).toBeEnabled();
        });
        expect(screen.queryByRole('status')).not.toBeInTheDocument();
    });

    it.each([
        ['wrong password on 403', new ApiError(403, 'Forbidden'), 'Wrong password'],
        ['wrong password when the old keys cannot be decrypted', OPERATION_ERROR, 'Wrong password'],
        ['weak password on 400', new ApiError(400, 'Bad Request'), 'Password too weak'],
        ['a generic error on 500', new ApiError(500, 'Server error'), 'Unable to change your password'],
        ['a generic error on network failure', new Error('Network error'), 'Unable to change your password'],
    ])('shows %s', async (_, error, message) => {
        updatePassword.mockRejectedValueOnce(error);
        render(<ChangePasswordPage />);

        fill();
        submit();

        expect(await screen.findByText(message)).toBeInTheDocument();
        expect(navigate).not.toHaveBeenCalled();
        await waitFor(() => {
            expect(screen.getByRole('button', { name: 'Submit' })).toBeEnabled();
        });
    });

    it('clears the previous error on a new attempt', async () => {
        updatePassword.mockResolvedValueOnce(undefined);
        render(<ChangePasswordPage />);

        fill(OLD_PASSWORD, NEW_PASSWORD, 'Different1!');
        submit();
        expect(await screen.findByText('Passwords don\'t match')).toBeInTheDocument();

        fill();
        submit();

        await waitFor(() => {
            expect(navigate).toHaveBeenCalledWith(-1);
        });
        expect(screen.queryByText('Passwords don\'t match')).not.toBeInTheDocument();
    });

    it('shakes the form on error', async () => {
        render(<ChangePasswordPage />);
        const form = document.querySelector('#login-form')!;
        expect(form).not.toHaveClass('form-shake');

        fill(OLD_PASSWORD, NEW_PASSWORD, 'Different1!');
        submit();

        await waitFor(() => {
            expect(form).toHaveClass('form-shake');
        });
    });
});
