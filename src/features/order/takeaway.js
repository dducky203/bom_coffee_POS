export function isTakeawayTable(table) {
  return table?.takeaway ?? (table?.type === 'DRINK' && table.name?.trim().toLocaleLowerCase('vi') === 'mang về')
}
