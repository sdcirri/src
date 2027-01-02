import { useState } from 'react';

import AccountCircleFill from '@material-symbols/svg-400/rounded/account_circle-fill.svg?react';

function UserAvatar({ userId, version = 0 }: { userId: string; version?: number }) {
    const [failed, setFailed] = useState(false);
    const query = version > 0 ? `?v=${version}` : '';

    return failed
        ? <AccountCircleFill />
        : <img src={`/api/users/${userId}/propic${query}`} alt="" onError={() => setFailed(true)}
        />;
}

export default UserAvatar;
