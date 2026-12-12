// The mobile card layout uses the table headers as field labels.
export const withCellLabels = <T extends { title: string }>(columns: T[]) =>
  columns.map((column) => ({
    ...column,
    customCell: () => ({ 'data-label': column.title }),
  }))
