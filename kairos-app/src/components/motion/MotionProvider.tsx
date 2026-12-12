import type { ReactNode } from 'react';
import { domAnimation, LazyMotion, MotionConfig } from 'framer-motion';

/**
 * App-wide animation runtime: load only the DOM animation features the product
 * uses, enforce `m` components, and respect the operating-system motion request.
 * Per-component policies still tune the product's standard/cinematic/ultra tiers.
 */
export function MotionProvider({ children }: { children: ReactNode }) {
  return (
    <LazyMotion features={domAnimation} strict>
      <MotionConfig reducedMotion="user">
        {children}
      </MotionConfig>
    </LazyMotion>
  );
}
