import { RotateCcw } from "lucide-react";

export type HypergraphFilterState = {
  nodeTypes: string[];
  hyperedgeTypes: string[];
  minRisk: number;
};

export function HypergraphFilters({
  nodeTypes,
  hyperedgeTypes,
  value,
  onChange,
}: {
  nodeTypes: string[];
  hyperedgeTypes: string[];
  value: HypergraphFilterState;
  onChange: (next: HypergraphFilterState) => void;
}) {
  function toggle(kind: "nodeTypes" | "hyperedgeTypes", item: string) {
    const selected = value[kind];
    onChange({
      ...value,
      [kind]: selected.includes(item) ? selected.filter((entry) => entry !== item) : [...selected, item],
    });
  }

  return (
    <section className="hyper-filters">
      <div className="hyper-filter-header">
        <h2>Filters</h2>
        <button className="icon-button" type="button" aria-label="Reset filters" title="Reset filters"
          disabled={!value.minRisk && !value.nodeTypes.length && !value.hyperedgeTypes.length}
          onClick={() => onChange({ nodeTypes: [], hyperedgeTypes: [], minRisk: 0 })}>
          <RotateCcw size={16} aria-hidden />
        </button>
      </div>
      <label className="hyper-risk-filter">
        <span>Minimum risk</span>
        <span className="hyper-risk-value" aria-hidden>{value.minRisk}</span>
        <input
          type="range"
          min="0"
          max="100"
          value={value.minRisk}
          onChange={(event) => onChange({ ...value, minRisk: Number(event.target.value) })}
        />
      </label>
      <fieldset>
        <legend>Node types</legend>
        {nodeTypes.map((type) => (
          <label className="check-row" key={type}>
            <input type="checkbox" checked={value.nodeTypes.includes(type)} onChange={() => toggle("nodeTypes", type)} />
            <span>{type}</span>
          </label>
        ))}
      </fieldset>
      <fieldset>
        <legend>Hyperedge types</legend>
        {hyperedgeTypes.map((type) => (
          <label className="check-row" key={type}>
            <input type="checkbox" checked={value.hyperedgeTypes.includes(type)} onChange={() => toggle("hyperedgeTypes", type)} />
            <span>{type.replace(/([a-z])([A-Z])/g, "$1 $2")}</span>
          </label>
        ))}
      </fieldset>
    </section>
  );
}
