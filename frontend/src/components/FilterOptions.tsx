export function FilterOptions({ label, options, selected, onToggle }: {
  label: string;
  options: string[];
  selected: string[];
  onToggle: (option: string) => void;
}) {
  if (!options.length) return null;

  return (
    <fieldset className="facet-options">
      <legend>{label}</legend>
      {options.map(option => (
        <label className="check-row" key={option}>
          <input type="checkbox" checked={selected.includes(option)} onChange={() => onToggle(option)} />
          <span>{option.replace(/_/g, " ").replace(/([a-z])([A-Z])/g, "$1 $2")}</span>
        </label>
      ))}
    </fieldset>
  );
}
