import { useRef, useState } from 'react';
import styles from './CancelControl.module.scss';

interface CancelControlProps {
  /** Names the order for screen readers: "buy 10 AAPL at 150.00". */
  orderName: string;
  disabled: boolean;
  onConfirm: () => void;
}

/** The Cancel button. It asks first, because a cancelled order cannot be restored. */
export function CancelControl({ orderName, disabled, onConfirm }: CancelControlProps) {
  const [isAsking, setIsAsking] = useState(false);
  const cancelButton = useRef<HTMLButtonElement>(null);

  /** The focused button is about to disappear, so the focus goes back to where it came from. */
  function keep() {
    setIsAsking(false);
    cancelButton.current?.focus();
  }

  return (
    <div className={styles.control}>
      <button
        ref={cancelButton}
        type="button"
        className={styles.button}
        disabled={disabled}
        aria-label={`Cancel ${orderName}`}
        onClick={() => setIsAsking(true)}
      >
        Cancel
      </button>

      {isAsking && (
        <div
          className={styles.question}
          role="group"
          aria-label={`Cancel ${orderName}?`}
          // Keeps the focus on a button inside, so a click here does not count as leaving (Safari).
          onMouseDown={(event) => event.preventDefault()}
          onBlur={(event) => {
            if (!event.currentTarget.contains(event.relatedTarget)) {
              setIsAsking(false);
            }
          }}
          onKeyDown={(event) => {
            if (event.key === 'Escape') {
              keep();
            }
          }}
        >
          <span>Cancel order?</span>
          <button
            type="button"
            className={styles.confirm}
            disabled={disabled}
            onClick={() => {
              setIsAsking(false);
              onConfirm();
            }}
          >
            Yes, cancel
          </button>
          {/* Covers the Cancel button and has the focus: a double click or Enter changes nothing. */}
          <button type="button" className={styles.button} autoFocus onClick={keep}>
            Keep
          </button>
        </div>
      )}
    </div>
  );
}
