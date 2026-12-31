import { Navigate, useNavigate } from 'react-router';

import FormPage from '@/components/FormPage.tsx';
import { useSession } from '@/session/useSession.ts';
import { ApiError } from '@/api/types.ts';

function ChangePasswordPage() {
    const { session, updatePassword } = useSession();
    const navigate = useNavigate();

    async function onSubmit(data: FormData) {
        const oldPassword = String(data.get('oldPassword') ?? '');
        const newPassword = String(data.get('newPassword') ?? '');
        const passwordConfirm = String(data.get('passwordConfirm') ?? '');

        if (newPassword === oldPassword) return 'New password is the same as the old password';
        if (newPassword.length < 8 || newPassword.length > 255) return 'Password must be between 8 and 255 characters';
        if (newPassword !== passwordConfirm) return 'Passwords don\'t match';

        try {
            await updatePassword(oldPassword, newPassword);
        } catch (err) {
            if (err instanceof Error && err.name === 'OperationError') return 'Wrong password';    // old keys can't be decrypted
            if (err instanceof ApiError && err.status === 403) return 'Wrong password';
            if (err instanceof ApiError && err.status === 400) return 'Password too weak';
            return 'Unable to change your password';
        }
        navigate(-1);
        return null;
    }

    if (session.status !== 'unlocked') return <Navigate to='/' replace />;

    return (
        <FormPage title='Update your password' onSubmit={onSubmit}>
            {pending => <>
                <label htmlFor='oldPassword'>Old password</label>
                <input id='oldPassword' type='password' name='oldPassword' placeholder='Old password' />
                <label htmlFor='newPassword'>New password</label>
                <input id='newPassword' type='password' name='newPassword' placeholder='New password' />
                <label htmlFor='passwordConfirm'>Confirm new password</label>
                <input id='passwordConfirm' type='password' name='passwordConfirm' placeholder='New password' />
                <button type='submit' disabled={pending}>Submit</button>
                <button type='button' onClick={() => navigate(-1)} disabled={pending}>Cancel</button>
            </>}
        </FormPage>
    )
}

export default ChangePasswordPage
