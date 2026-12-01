import { RoundEquipmentTabs } from "@/components/field/RoundEquipmentTabs";

type PageProps = { params: Promise<{ token: string }> };

export default async function RoundScanPage({ params }: PageProps) {
  const { token } = await params;
  return <RoundEquipmentTabs qrToken={token} />;
}