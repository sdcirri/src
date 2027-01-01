import { useState } from 'react';

import AccountCircleFill from '@material-symbols/svg-400/rounded/account_circle-fill.svg?react';

function UserAvatar({ userId }: { userId: string }) {
    const [failed, setFailed] = useState(false);

    return failed
        ? <AccountCircleFill />
        : <img src={`/api/users/${userId}/propic`} alt="" onError={() => setFailed(true)}
        />;
}

export default UserAvatar;
