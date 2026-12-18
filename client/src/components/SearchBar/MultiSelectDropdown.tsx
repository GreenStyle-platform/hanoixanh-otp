import { ChangeEvent, useEffect, useRef, useState } from 'react';
import { Form } from 'react-bootstrap';

type MultiSelectDropdownOption<T> = {
  id: T;
  label: string;
};

type MultiSelectDropdownProps<T> = {
  label: string;
  options: MultiSelectDropdownOption<T>[];
  values: T[];
  onChange: (value: T[]) => void;
  // [Hanoi Phase 3] Tiền tố id riêng để nhiều MultiSelectDropdown không bị trùng DOM id
  idPrefix?: string;
};

const MultiSelectDropdown = <T = unknown,>({
  label,
  options,
  values,
  onChange,
  idPrefix = 'multiSelectDropdown',
}: MultiSelectDropdownProps<T>) => {
  const [isOpen, setIsOpen] = useState(false);
  const dropdownRef = useRef<HTMLDivElement>(null);

  const toggleDropdown = () => {
    setIsOpen(!isOpen);
  };

  const handleOptionChange = (event: ChangeEvent<HTMLInputElement>) => {
    const optionId = event.target.value as T;
    const isChecked = event.target.checked;

    if (isChecked) {
      onChange([...values, optionId]);
    } else {
      onChange(values.filter((id) => id !== optionId));
    }
  };

  // Close dropdown when clicking outside
  useEffect(() => {
    const handleClickOutside = (event: MouseEvent) => {
      if (dropdownRef.current && !dropdownRef.current.contains(event.target as Node)) {
        setIsOpen(false);
      }
    };

    if (isOpen) {
      document.addEventListener('mousedown', handleClickOutside);
    }

    return () => {
      document.removeEventListener('mousedown', handleClickOutside);
    };
  }, [isOpen]);

  return (
    <div className={`dropdown ${isOpen ? 'show' : ''}`} ref={dropdownRef}>
      <Form.Label column="sm" htmlFor={idPrefix}>
        {label}
      </Form.Label>
      <Form.Control
        type="text"
        id={idPrefix}
        size="sm"
        className="input-medium"
        value={values.length > 0 ? values.join(', ') : 'Not selected'}
        onClick={toggleDropdown}
        onChange={() => {}}
      />
      <div style={{ minWidth: '180px' }} className={`dropdown-menu ${isOpen ? 'show' : ''}`}>
        {options.map((option) => (
          <Form.Check
            style={{ marginLeft: '10%' }}
            key={`${option.id}`}
            type="checkbox"
            id={`${idPrefix}_option_${option.id}`}
            label={option.label}
            checked={values.includes(option.id)}
            onChange={handleOptionChange}
            value={`${option.id}`}
          />
        ))}
      </div>
    </div>
  );
};

export default MultiSelectDropdown;
