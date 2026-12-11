export function isManagementAccessAllowed(environment: string | undefined): boolean {
  return environment !== "production";
}
