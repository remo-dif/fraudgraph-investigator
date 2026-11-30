import { RotateCcw } from "lucide-react";
import { FilterOptions } from "../../../components/FilterOptions";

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
      <FilterOptions label="Node types" options={nodeTypes} selected={value.nodeTypes}
        onToggle={type => toggle("nodeTypes", type)} />
      <FilterOptions label="Hyperedge types" options={hyperedgeTypes} selected={value.hyperedgeTypes}
        onToggle={type => toggle("hyperedgeTypes", type)} />
    </section>
  );
}
