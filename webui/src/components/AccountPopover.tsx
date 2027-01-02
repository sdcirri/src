import { type SubmitEvent, useState } from 'react';
import { useNavigate } from 'react-router';

import AvatarDialog from '@/components/AvatarDialog.tsx';
import UserAvatar from '@/components/UserAvatar';

import { changeDisplayName, changeUsername } from '@/api/users.ts';
import { useSession } from '@/session/useSession.ts';

import '@/css/popover.css';
import '@/css/forms.css';

function AccountPopover() {
    const { session, updateUser } = useSession();
    const navigate = useNavigate();
    const [accountOpen, setAccountOpen] = useState(false);
    const [avatarOpen, setAvatarOpen] = useState(false);
    const [avatarVersion, setAvatarVersion] = useState(0);

    async function onSubmit(e: SubmitEvent<HTMLFormElement>) {
        e.preventDefault();
        if (!session.user) return;

        const data = new FormData(e.currentTarget);
        const username = String(data.get('username') ?? '');
        const displayName = String(data.get('displayName') ?? '');

        let user = null;
        if (session.user.username !== username && username.length >= 3)
            user = await changeUsername(username);
        if (session.user.displayName !== displayName && displayName.length > 0)
            user = await changeDisplayName(displayName);
        if (user) updateUser(user);

        setAccountOpen(false);
    }

    function onAvatarChanged() {
        setAvatarVersion(version => version + 1);
        setAvatarOpen(false);
    }

    return (
        <div className='account-menu'>
            <button
                type='button'
                className='topbar-button'
                aria-label='My account'
                aria-expanded={accountOpen}
                aria-controls='account-popover'
                onClick={() => setAccountOpen(open => !open)}
            >
                <UserAvatar key={avatarVersion} userId={session.user?.id ?? ''} version={avatarVersion} />
            </button>
            {session.user && (
                <div
                    id='account-popover'
                    className={accountOpen ? 'account-popover is-open' : 'account-popover'}
                    role='dialog'
                    aria-label='My account'
                    aria-hidden={!accountOpen}
                    inert={!accountOpen}
                >
                    <form className='form' onSubmit={onSubmit}>
                        <h4>My account</h4>
                        <div className='center'>
                            <UserAvatar key={avatarVersion} userId={session.user.id} version={avatarVersion} />
                            <button type='button' onClick={() => setAvatarOpen(true)}>Change avatar</button>
                        </div>
                        <label htmlFor='displayName'>Display name</label>
                        <input
                            id='displayName'
                            name='displayName'
                            defaultValue={session.user.displayName ?? ''}
                        />
                        <label htmlFor='username'>Username</label>
                        <input
                            id='username'
                            name='username'
                            defaultValue={session.user.username}
                        />
                        <button type='submit'>Save</button>
                        <button type='button' onClick={() => setAccountOpen(false)}>Cancel</button>
                        <button type='button' onClick={() => navigate('/password')}>Change your password</button>
                    </form>
                </div>
            )}
            {avatarOpen && <AvatarDialog onClose={() => setAvatarOpen(false)} onChanged={onAvatarChanged} />}
        </div>
    );
}

export default AccountPopover
