import { DEV_USERS } from '../../devUsers';
import styles from './UserSwitcher.module.scss';

interface UserSwitcherProps {
  userId: string;
  onChange: (userId: string) => void;
}

export function UserSwitcher({ userId, onChange }: UserSwitcherProps) {
  return (
    <div className={styles.switcher} role="group" aria-label="Current user">
      {DEV_USERS.map((user) => (
        <button
          key={user.id}
          type="button"
          className={styles.user}
          aria-pressed={user.id === userId}
          onClick={() => onChange(user.id)}
        >
          {user.name}
        </button>
      ))}
    </div>
  );
}
