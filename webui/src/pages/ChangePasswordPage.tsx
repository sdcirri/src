import { type SubmitEvent, useState } from 'react';
import { Navigate, useNavigate } from 'react-router';

import { M3LoadingIndicator } from '@alerix/m3-loading-indicator/react';

import { useSession } from '@/session/useSession.ts';
import { ApiError } from '@/api/types.ts';

import '@/css/forms.css';
import '@/css/main.css';

function ChangePasswordPage() {
    const { session, updatePassword } = useSession();
    const navigate = useNavigate();
    const [error, setError] = useState<string | null>(null);
    const [shake, setShake] = useState(false);
    const [pending, setPending] = useState(false);

    function showError(message: string) {
        setError(message);
        setShake(false);
        requestAnimationFrame(() => setShake(true));
    }

    async function onSubmit(e: SubmitEvent<HTMLFormElement>) {
        e.preventDefault();
        const data = new FormData(e.currentTarget);
        const oldPassword = String(data.get('oldPassword') ?? '');
        const newPassword = String(data.get('newPassword') ?? '');
        const passwordConfirm = String(data.get('passwordConfirm') ?? '');

        setError(null);
        setPending(true);

        if (newPassword === oldPassword) {
            showError('New password is the same as the old password');
            setPending(false);
            return;
        }
        if (newPassword.length < 8 || newPassword.length > 255) {
            showError('Password must be between 8 and 255 characters');
            setPending(false);
            return;
        }
        if (newPassword !== passwordConfirm) {
            showError('Passwords don\'t match');
            setPending(false);
            return;
        }

        try {
            await updatePassword(oldPassword, newPassword);
            navigate(-1);
        } catch (err) {
            if (err instanceof Error && err.name === 'OperationError') {    // old keys can't be decrypted
                showError('Wrong password');
            } else if (!(err instanceof ApiError)) {
                showError('Unable to change your password');
            } else {
                switch (err.status) {
                    case 403:
                        showError('Wrong password');
                        break;
                    case 400:
                        showError('Password too weak');
                        break;
                    default:
                        showError('Unable to change your password');
                }
            }
        } finally {
            setPending(false);
        }
    }

    if (session.status !== 'unlocked') return <Navigate to='/' replace />;

    return (
        <div id='root-container' className='center'>
            <form
                id='login-form'
                className={shake ? 'form center form-shake' : 'form center'}
                onSubmit={onSubmit}
                onAnimationEnd={(e) => { if (e.target === e.currentTarget) setShake(false); }}
            >
                <h4>Update your password</h4>
                {error && <p className='form-error'>{error}</p>}
                <label htmlFor='oldPassword'>Old password</label>
                <input id='oldPassword' type='password' name='oldPassword' placeholder='Old password' />
                <label htmlFor='newPassword'>New password</label>
                <input id='newPassword' type='password' name='newPassword' placeholder='New password' />
                <label htmlFor='passwordConfirm'>Confirm new password</label>
                <input id='passwordConfirm' type='password' name='passwordConfirm' placeholder='New password' />
                <button type='submit' disabled={pending}>Submit</button>
                <button type='button' onClick={() => navigate(-1)} disabled={pending}>Cancel</button>
                {pending && <M3LoadingIndicator size={128} className='spinner' />}
            </form>
        </div>
    )
}

export default ChangePasswordPage
