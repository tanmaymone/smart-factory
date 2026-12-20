import type { ReactElement } from "react";
import { render, type RenderOptions } from "@testing-library/react";
import { HelpModeProvider } from "@/components/help/HelpModeProvider";

type Options = RenderOptions & {
  definitionsVisible?: boolean;
};

export function renderWithHelpMode(ui: ReactElement, options?: Options) {
  const { definitionsVisible = true, ...renderOptions } = options ?? {};
  return render(
    <HelpModeProvider defaultDefinitionsVisible={definitionsVisible}>{ui}</HelpModeProvider>,
    renderOptions,
  );
}